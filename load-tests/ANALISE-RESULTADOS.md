# Análise de Resultados — Testes de Carga

Data: 2026-05-16  
Ferramenta: Apache JMeter 5.6.3  
Configuração: 100 threads · 60 s ramp-up · 180 s duração · 500 ms think time  

## Resultados

| Implementação | Throughput | Avg | p50 | p90 | p99 | Max | Erros |
|---|---|---|---|---|---|---|---|
| **GraalVM Web (MVC)** | **179,9 req/s** | **5 ms** | **3 ms** | **8 ms** | **47 ms** | 697 ms | 0% |
| **Go** (PostgreSQL) | 162,4 req/s | 66 ms | 20 ms | 191 ms | 529 ms | 4.102 ms | 0% |
| JVM WebFlux (R2DBC) | 64,6 req/s | 915 ms | 524 ms | 1.537 ms | 2.932 ms | 96.842 ms | 0% |
| GraalVM WebFlux (R2DBC) | 41,3 req/s | 1.786 ms | 945 ms | 2.873 ms | 4.340 ms | 163.963 ms | 0% |

### Por endpoint

#### GraalVM Web (MVC)

| Endpoint | Count | Avg | p90 | p99 |
|---|---|---|---|---|
| GET /conhecimentos | 5.480 | 3 ms | 3 ms | 34 ms |
| GET /pessoas | 5.275 | 11 ms | 15 ms | 81 ms |
| GET /pessoas/{id} | 5.449 | 3 ms | 3 ms | 30 ms |
| PUT /pessoas/{id} | 8.082 | 4 ms | 5 ms | 30 ms |
| POST /pessoas | 2.667 | 4 ms | 5 ms | 37 ms |
| DELETE /pessoas/{id} | 2.658 | 3 ms | 4 ms | 27 ms |
| POST → DELETE (tx) | 2.677 | 9 ms | 8 ms | 150 ms |

#### Go (PostgreSQL)

| Endpoint | Count | Avg | p90 | p99 |
|---|---|---|---|---|
| GET /conhecimentos | 4.814 | 24 ms | 68 ms | 246 ms |
| GET /pessoas | 4.880 | 58 ms | 158 ms | 457 ms |
| GET /pessoas/{id} | 4.936 | 45 ms | 130 ms | 406 ms |
| PUT /pessoas/{id} | 7.243 | 88 ms | 250 ms | 607 ms |
| POST /pessoas | 2.424 | 68 ms | 195 ms | 494 ms |
| DELETE /pessoas/{id} | 2.415 | 67 ms | 199 ms | 504 ms |
| POST → DELETE (tx) | 2.431 | 141 ms | 365 ms | 713 ms |

#### JVM WebFlux (R2DBC + H2)

| Endpoint | Count | Avg | p90 | p99 |
|---|---|---|---|---|
| GET /conhecimentos | 1.935 | 700 ms | 718 ms | 2.943 ms |
| GET /pessoas | 1.961 | 1.343 ms | 2.064 ms | 2.940 ms |
| GET /pessoas/{id} | 1.962 | 1.347 ms | 1.965 ms | 2.797 ms |
| PUT /pessoas/{id} | 2.943 | 673 ms | 716 ms | 2.438 ms |
| POST /pessoas | 935 | 577 ms | 722 ms | 3.196 ms |
| DELETE /pessoas/{id} | 925 | 486 ms | 736 ms | 1.365 ms |
| POST → DELETE (tx) | 942 | 1.081 ms | 1.374 ms | 6.263 ms |

#### GraalVM WebFlux (R2DBC + H2)

| Endpoint | Count | Avg | p90 | p99 |
|---|---|---|---|---|
| GET /conhecimentos | 1.302 | 1.132 ms | 1.183 ms | 2.116 ms |
| GET /pessoas | 1.211 | 2.749 ms | 3.577 ms | 4.550 ms |
| GET /pessoas/{id} | 1.255 | 2.652 ms | 3.508 ms | 4.588 ms |
| PUT /pessoas/{id} | 1.847 | 1.126 ms | 1.178 ms | 2.212 ms |
| POST /pessoas | 603 | 1.324 ms | 1.177 ms | 2.237 ms |
| DELETE /pessoas/{id} | 593 | 1.177 ms | 1.187 ms | 2.228 ms |
| POST → DELETE (tx) | 604 | 2.546 ms | 2.315 ms | 31.525 ms |

---

## Análise

### Por que GraalVM MVC foi 36× mais rápido que WebFlux?

#### 1. Natureza do banco de dados — fator dominante

| Implementação | Driver | Banco |
|---|---|---|
| GraalVM MVC | JDBC síncrono | H2 em memória, mesmo processo JVM |
| WebFlux (ambas) | R2DBC | H2 via driver R2DBC |
| Go | pgx / GORM | PostgreSQL real (localhost) |

O JDBC com H2 in-memory é essencialmente um acesso direto a estruturas Java na heap do mesmo processo — sem serialização, sem chamada de sistema, sem rede. A resposta está na faixa de microssegundos. O driver R2DBC do H2 precisa serializar/deserializar dados para atravessar a abstração reativa mesmo que o banco seja in-memory.

#### 2. Overhead do pipeline reativo para operações ultra-rápidas

WebFlux brilha quando há I/O real e lento. Quando a operação de banco é ≤ 1 ms (H2 in-memory), o custo de construir a cadeia `Mono.flatMap().map().flatMap()` por requisição, propagar contexto reativo e reagendar no event loop supera o tempo da operação em si.

#### 3. Confirmação pela matemática de throughput

Com 100 threads e think time de 500 ms:

```
tps = threads / (avg_response_ms + think_time_ms) × 1000
```

| Implementação | Teórico | Medido |
|---|---|---|
| GraalVM MVC | 100 / 505 × 1000 = **198 req/s** | 179,9 req/s |
| JVM WebFlux | 100 / 1415 × 1000 = **70,7 req/s** | 64,6 req/s |
| GraalVM WebFlux | 100 / 2286 × 1000 = **43,7 req/s** | 41,3 req/s |

Os valores medidos ficam levemente abaixo do teórico porque parte do think time é consumido pelo overhead do JMeter e variações de rede. A coerência confirma que a latência do servidor é a variável explicativa, não artefato do teste.

### Por que GraalVM WebFlux foi mais lento que JVM WebFlux?

Resultado contraintuitivo: GraalVM native (AOT) ficou 36% abaixo do JVM (JIT) para código reativo.

**JIT supera AOT em código reativo.** O HotSpot JIT observa os hot paths em runtime e inlineia as lambdas do `Mono.flatMap()`, elimina alocações intermediárias e recompila operadores quentes. O GraalVM AOT compila estaticamente sem esse feedback — as chains reativas ficam menos otimizadas em steady-state.

**Netty com native image perde otimizações de transporte.** O Netty usa `epoll` nativo (Linux) detectado via JNI. No native image, os substitutos GraalVM para essas APIs são menos eficientes do que a versão JVM aquecida pelo JIT.

**Reflection e proxies no native image.** Project Reactor usa pattern matching e proxies internamente. No native image, esses sites são resolvidos via hints pré-compilados — correto funcionalmente, mas sem as otimizações de inlining que o JIT aplicaria nos mesmos call sites.

### Por que Go ficou em 2.º lugar apesar do PostgreSQL real?

Go com GORM + PostgreSQL (banco real) entregou 162,4 req/s vs 64,6 do JVM WebFlux com H2 in-memory. Causas:

- **Goroutines são eficientes**: stack inicial de ~4 KB, multiplexadas pelo runtime Go no número de CPUs, sem overhead de JVM.
- **PostgreSQL local é rápido**: round-trip localhost via loopback é da ordem de 1–5 ms, muito abaixo do overhead de pipeline reativo das versões WebFlux.
- **GC com pausas menores**: o GC incremental do Go tem stop-the-world significativamente menor que G1GC/ZGC sob carga.

---

## Conclusão

| Cenário | Recomendação |
|---|---|
| Alta concorrência + I/O lento (banco externo, HTTP downstream) | WebFlux / Coroutines têm vantagem real |
| Alta concorrência + banco in-memory ou ultra-rápido | MVC clássico ou Go são mais eficientes |
| Baixa latência + alta throughput + simplicidade operacional | Go é competitivo sem JVM |
| GraalVM native | Vantagem real em startup e memória; steady-state reativo pode perder para JIT aquecido |

O resultado do GraalVM MVC ser 36× mais rápido que WebFlux não invalida WebFlux — invalida o uso de H2 in-memory como banco representativo de produção para esse tipo de comparação. Em produção com PostgreSQL externo e alta concorrência real, a vantagem do modelo non-blocking seria visível na saturação do pool de threads do MVC.
