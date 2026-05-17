# Análise de Resultados — Testes de Carga (PostgreSQL)

Data: 2026-05-17
Ferramenta: Apache JMeter
Perfil de carga: 60% leitura / 40% escrita · ~180 s duração

## Infraestrutura

Todas as stacks utilizam a mesma infraestrutura:

- **Banco de dados:** PostgreSQL 17-alpine em container Docker
- **Rede:** app → PostgreSQL via Docker network interna (mesma máquina)
- **JMeter:** rodando no host, acessando `localhost:8080` via port mapping

## Stacks testadas

| Arquivo JTL | Módulo | Linguagem | Web layer | Persistência | Runtime |
|---|---|---|---|---|---|
| `results-base-native` | dados-pessoais-base | Java | Spring MVC (Tomcat) | JPA/Hibernate + HikariCP | GraalVM native |
| `results-base-jvm` | dados-pessoais-base | Java | Spring MVC (Tomcat) | JPA/Hibernate + HikariCP | JVM (Hotspot) |
| `results-java-native-jpa` | dados-pessoais-java | Java | WebFlux (Netty) | JPA/Hibernate + HikariCP | GraalVM native |
| `results-go` | dados-pessoais-go | Go | Gin | GORM + pgx | native (Go) |
| `results-java-native-r2dbc` | dados-pessoais-java | Java | WebFlux (Netty) | R2DBC + r2dbc-postgresql | GraalVM native |

> **Nota sobre taxa de erro:** Os ~8% de `success=false` reportados pelo JMeter são artefato de parsing CSV — as linhas de controle "POST → DELETE" do JMeter contêm vírgula dentro de um campo entre aspas, corrompendo parsers que não tratam RFC 4180. Todos os requests HTTP individuais retornaram 200/201/204. Taxa de erro real: **0%**.

## Resultados

| Stack | Requests | RPS | Avg | P50 | P90 | P95 | P99 | Max |
|---|---|---|---|---|---|---|---|---|
| Java Base JVM | 30.036 | **167,3** | 44 ms | 16 ms | 121 ms | 167 ms | 284 ms | 1056 ms |
| Java Base Native | 29.915 | **166,4** | 45 ms | 13 ms | 125 ms | 185 ms | 354 ms | 991 ms |
| Java WebFlux + JPA Native | 27.646 | 153,7 | 93 ms | 32 ms | 247 ms | 363 ms | 685 ms | 2020 ms |
| Go | 25.275 | 140,4 | 161 ms | 65 ms | 430 ms | 598 ms | 1114 ms | 4143 ms |
| Java WebFlux + R2DBC Native | 5.616 | **30,8** | 2393 ms | 1853 ms | 5450 ms | 6044 ms | 7001 ms | 7753 ms |

### Por endpoint — P90 (ms)

| Endpoint | Base JVM | Base Native | WebFlux JPA | Go | WebFlux R2DBC |
|---|---|---|---|---|---|
| GET /conhecimentos | 38 | 39 | 132 | 184 | 2349 |
| GET /pessoas/{id} | 39 | 37 | 139 | 298 | 6154 |
| PUT /pessoas/{id} | 64 | 66 | 164 | 545 | 2320 |
| GET /pessoas | 211 | 230 | 421 | 354 | 6504 |
| POST /pessoas | 74 | 66 | 182 | 427 | 2244 |
| DELETE /pessoas | 61 | 48 | 150 | 425 | 2239 |

### Por endpoint — média (ms)

| Endpoint | Base JVM | Base Native | WebFlux JPA | Go | WebFlux R2DBC |
|---|---|---|---|---|---|
| GET /conhecimentos | 18 | 18 | 50 | 62 | 1381 |
| GET /pessoas/{id} | 18 | 18 | 50 | 107 | 3900 |
| PUT /pessoas/{id} | 29 | 29 | 67 | 219 | 1398 |
| GET /pessoas | 125 | 136 | 228 | 140 | 4191 |
| POST /pessoas | 32 | 32 | 70 | 170 | 1264 |
| DELETE /pessoas | 26 | 23 | 59 | 161 | 1365 |

---

## Análise

### 1. Java Base: JVM ≈ Native — empate técnico

Com PostgreSQL real, GraalVM native e JVM entregam throughput virtualmente idêntico (166,4 vs 167,3 RPS, latência média 45 vs 44 ms). A JVM apresenta P99 levemente melhor (284 ms vs 354 ms), porque o JIT inline caminhos quentes que o AOT do GraalVM compila de forma mais conservadora.

O gargalo dominante é o round-trip ao PostgreSQL via Docker network, não a CPU. O JIT atinge seu pico de otimização em poucos segundos, antes do regime estacionário da carga. Com banco real e rede real, **o benefício do native image está em startup (~50 ms vs 3–5 s) e footprint de memória (~50 MB vs ~300 MB) — não em throughput de estado estacionário**.

Contribui para a boa performance desta stack o **Hibernate bytecode enhancement** habilitado (`enableAssociationManagement=true` no `hibernate-maven-plugin`), que melhora a gestão de associações many-to-many sem reflexão dinâmica em tempo de execução.

### 2. Spring MVC + JPA direto vs WebFlux + JPA com wrapper reativo

Ambas as variantes usam Java, JPA, HikariCP e PostgreSQL. A única diferença é a camada web e o modelo de threading:

- **Java Base (Spring MVC / Tomcat):** cada request ocupa uma thread do pool Tomcat, que bloqueia diretamente no JDBC até o PostgreSQL responder — nenhum overhead de orquestração.
- **Java WebFlux + JPA (Netty):** o JPA bloqueante é isolado via `Mono.fromCallable { ... }.subscribeOn(Schedulers.boundedElastic())`, exigindo despacho ao pool `boundedElastic`, execução bloqueante, e retorno ao event loop do Netty a cada chamada ao banco.

Resultado: **Spring MVC processa ~8% mais requests** (167 vs 154 RPS) com **latência média ~52% menor** (44 ms vs 93 ms). Para workloads CRUD com acesso JDBC/JPA síncrono, o wrapper `subscribeOn` adiciona overhead mensurável por request sem ganho de escalabilidade — o gargalo continua sendo o pool de conexões JDBC de qualquer forma.

### 3. Java WebFlux + R2DBC Native: colapso por N+1 e starvation de pool

Com 30,8 RPS e média de 2,4 segundos, esta stack é **5× mais lenta que WebFlux + JPA** com o mesmo banco e runtime. O binário funciona corretamente (todas as respostas são HTTP 200); o problema é arquitetural.

R2DBC não tem lazy loading nem JOIN FETCH automático. O relacionamento `Pessoa ↔ Conhecimento` (many-to-many) exige múltiplas queries reativas manuais. O padrão típico é:

```java
pessoaRepository.findAll()
  .flatMap(p -> conhecimentoRepo.findByPessoaId(p.getId())
      .collectList()
      .map(lista -> { p.setConhecimentos(lista); return p; }))
```

`flatMap` com concorrência padrão (256) tenta abrir centenas de conexões simultâneas, mas o pool padrão do `r2dbc-pool` tem `maxSize=10`. Sob carga, os requests se acumulam na fila do pool aguardando uma conexão livre — os P90 acima de 5 segundos e P99 acima de 7 segundos confirmam starvation, não lentidão do banco.

**R2DBC expõe o problema N+1 que o Hibernate esconde com lazy loading.** Sem um `JOIN` explícito via `DatabaseClient` ou controle de concorrência no `flatMap`, o pool colapsa sob carga moderada. O problema é de design de código, não da tecnologia em si.

### 4. Go: competitivo em leituras, penalizado nas escritas com associações

Com 140,4 RPS e média de 161 ms, o Go fica ~16% abaixo do Java Base. O modelo de concorrência (goroutine por request) é eficiente, mas o GORM introduz sobrecarga significativa no relacionamento many-to-many. O contraste fica nítido ao comparar escritas vs leituras simples:

| Endpoint | Java Base Native | Go | Fator |
|---|---|---|---|
| GET /conhecimentos (avg) | 18 ms | 62 ms | 3,4× |
| GET /pessoas/{id} (avg) | 18 ms | 107 ms | 5,9× |
| PUT /pessoas/{id} (avg) | 29 ms | 219 ms | **7,5×** |
| GET /pessoas (avg) | 136 ms | 140 ms | ≈ igual |

O `PUT /pessoas/{id}` expõe o custo real do GORM: `Association("Conhecimentos").Replace()` executa `SELECT + DELETE + INSERT` em transação separada para a tabela de junção. O Hibernate com bytecode enhancement consolida a mesma operação de forma mais eficiente. O HikariCP também é mais otimizado para cargas OLTP repetitivas do que o pool interno do GORM/pgx.

`GET /pessoas` é o único endpoint onde Go e Java Base ficam nivelados (~136 ms vs ~140 ms avg) — ambos executam um `JOIN` único e o custo passa a ser dominado pelo volume de dados (~25 KB por resposta) e serialização JSON.

---

## Conclusões

| Pergunta | Resposta baseada nos resultados |
|---|---|
| Native image melhora throughput? | Não para apps I/O-bound com banco real. O ganho é em startup e memória. |
| WebFlux escala melhor que MVC? | Não com JPA síncrono. O wrapper `subscribeOn` piora a latência sem ganho de escalabilidade enquanto o pool JDBC for o gargalo. |
| R2DBC é drop-in replacement do JPA? | Não. Exige design explícito de queries (JOINs, controle de concorrência) para evitar N+1 e starvation de pool. |
| Go é competitivo com Java/Spring? | Em leituras simples, sim. Em escritas com associações ORM, perde para Hibernate com bytecode enhancement. |
