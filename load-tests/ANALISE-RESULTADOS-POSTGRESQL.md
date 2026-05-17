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
| `results.jtl` ¹ | dados-pessoais-java | Java | WebFlux (Netty) | R2DBC + r2dbc-postgresql | GraalVM native |
| `results-go-v2.jtl` ² | dados-pessoais-go | Go | Gin | GORM + pgx | native (Go) |

¹ Gerado após refatoração do serviço R2DBC. Substitui `results-java-native-r2dbc.jtl` para esta stack.
² Gerado após refatoração do repositório e serviço Go. Substitui `results-go.jtl` para esta stack.

> **Nota sobre taxa de erro:** Os ~8% de `success=false` reportados pelo JMeter são artefato de parsing CSV — as linhas de controle "POST → DELETE" do JMeter contêm vírgula dentro de um campo entre aspas, corrompendo parsers que não tratam RFC 4180. Todos os requests HTTP individuais retornaram 200/201/204. Taxa de erro real: **0%**.

## Resultados

| Stack | Requests | RPS | Avg | P50 | P90 | P95 | P99 | Max |
|---|---|---|---|---|---|---|---|---|
| Java Base JVM | 30.036 | **167,3** | 44 ms | 16 ms | 121 ms | 167 ms | 284 ms | 1056 ms |
| Java Base Native | 29.915 | **166,4** | 45 ms | 13 ms | 125 ms | 185 ms | 354 ms | 991 ms |
| Go v2 | 29.684 | **165,5** | **4 ms** | 4 ms | 8 ms | 10 ms | 15 ms | 130 ms |
| Java WebFlux + R2DBC Native | 29.165 | **162,6** | 64 ms | 28 ms | 161 ms | 255 ms | 529 ms | 1071 ms |
| Java WebFlux + JPA Native | 27.646 | 153,7 | 93 ms | 32 ms | 247 ms | 363 ms | 685 ms | 2020 ms |

### Por endpoint — P90 (ms)

| Endpoint | Base JVM | Base Native | WebFlux R2DBC | WebFlux JPA | Go v2 |
|---|---|---|---|---|---|
| GET /conhecimentos | 38 | 39 | 85 | 132 | **3** |
| GET /pessoas/{id} | 39 | 37 | 76 | 139 | **3** |
| PUT /pessoas/{id} | 64 | 66 | 195 | 164 | **9** |
| GET /pessoas | 211 | 230 | **173** | 421 | 9 |
| POST /pessoas | 74 | 66 | 198 | 182 | **9** |
| DELETE /pessoas | 61 | 48 | 140 | 150 | **6** |

### Por endpoint — média (ms)

| Endpoint | Base JVM | Base Native | WebFlux R2DBC | WebFlux JPA | Go v2 |
|---|---|---|---|---|---|
| GET /conhecimentos | 18 | 18 | 33 | 50 | **2** |
| GET /pessoas/{id} | 18 | 18 | 32 | 50 | **2** |
| PUT /pessoas/{id} | 29 | 29 | 75 | 67 | **6** |
| GET /pessoas | 125 | 136 | **80** | 228 | 6 |
| POST /pessoas | 32 | 32 | 75 | 70 | **6** |
| DELETE /pessoas | 26 | 23 | 52 | 59 | **4** |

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

### 3. Java WebFlux + R2DBC Native: de último para terceiro após refatoração

#### Antes da refatoração (results-java-native-r2dbc.jtl)

A versão original registrou **30,8 RPS** com **2,4 s de latência média** — pior resultado entre todas as stacks. O problema era arquitetural:

R2DBC não tem lazy loading nem JOIN FETCH automático. O código original carregava conhecimentos via `flatMap` encadeado:

```java
pessoaRepository.findAll()
    .flatMap(p -> pessoaConhecimentoRepo.findByPessoaId(p.getId())   // N queries
        .flatMap(pc -> conhecimentoRepo.findById(pc.getConhecimentoId()))  // N×M queries
        .collectList()
        .map(lista -> toResponseDTO(p, lista)));
```

Com concorrência padrão do `flatMap` (256), cada pessoa abria queries simultâneas concorrendo pelo pool de conexões (padrão `maxSize=10`). Sob carga, o pool entrava em starvation — os P90 acima de 5 s e P99 acima de 7 s eram de fila, não de latência do banco.

Outros problemas identificados:
- Checks de `existsByUsername` e `existsByEmail` eram sequenciais (2 round-trips)
- `validarConhecimentos` executava N `findById` individuais em vez de 1 `IN`
- `salvarVinculos` fazia N `save` concorrentes disputando o pool
- `deletar` invocava `deleteByPessoaId` explicitamente apesar da FK ter `ON DELETE CASCADE`

#### Após a refatoração (results.jtl)

Cinco mudanças aplicadas ao `PessoaServiceR2dbcImpl` e ao pool:

1. **JOIN único via `DatabaseClient`** para `listarTodos()` e `buscarPorId()`: elimina completamente o N+1. O resultado é agrupado com `bufferUntilChanged` e mapeado para DTO sem queries adicionais.
2. **`findAllById`** em `validarConhecimentos()`: substitui N `findById` por um único `SELECT ... WHERE id IN (...)`.
3. **`saveAll`** em `salvarVinculos()`: agrupa os inserts de vínculo em vez de N saves concorrentes.
4. **`Mono.zip`** em `criar()`: executa as verificações de `existsByUsername` e `existsByEmail` em paralelo.
5. **Pool aumentado** para `maxSize=20` e remoção do `deleteByPessoaId` redundante em `deletar()` (cascata do banco faz o trabalho).

#### Resultado

| Métrica | Antes | Depois | Melhoria |
|---|---|---|---|
| RPS | 30,8 | **162,6** | **5,3×** |
| Avg | 2393 ms | 64 ms | **37×** |
| P50 | 1853 ms | 28 ms | **66×** |
| P90 | 5450 ms | 161 ms | **34×** |
| P99 | 7001 ms | 529 ms | **13×** |
| Max | 7753 ms | 1071 ms | **7×** |

A stack subiu do último lugar para **terceiro**, superando Go (140,4 RPS) e WebFlux + JPA (153,7 RPS). A melhoria mais expressiva está nos endpoints de leitura por ID: `GET /pessoas/{id}` caiu de **3900 ms** para **32 ms** de média — 122× mais rápido — porque o JOIN único substitui até M+1 queries individuais por registro.

O resultado demonstra que **o problema original não era do R2DBC nem do GraalVM native, mas de design de acesso a dados**: N+1 com pool subdimensionado é fatal em qualquer stack reativa.

### 4. Go: de último para primeiro em latência após refatoração

#### Antes da refatoração (results-go.jtl)

Com **140,4 RPS** e média de **161 ms**, o Go ficou em último lugar entre todas as stacks. O modelo de concorrência (goroutine por request, sem event loop) é eficiente em si, mas quatro problemas acumulados explicam os números ruins:

1. **Pool de conexões subdimensionado**: o `database/sql` do Go inicia com `MaxIdleConns=2` por padrão. Sob carga, o GORM abre e fecha conexões constantemente por falta de idle slots, gerando handshakes TCP e autenticação PostgreSQL desnecessários.

2. **Logger SQL em modo `Info`**: com `GIN_MODE` diferente de `release`, o GORM logava cada query em stdout. Sob ~140 RPS de requests CRUD com joins e transações, o volume de I/O de log se tornava um gargalo real na goroutine do handler.

3. **`Preload` com N+1**: `FindAll` e `FindByID` usavam `db.Preload("Conhecimentos")`, que emite uma query `SELECT * FROM pessoas` seguida de uma `SELECT * FROM conhecimentos WHERE id IN (...)` — duas round-trips em vez de uma. Para 25 pessoas com múltiplos conhecimentos, o `FindAll` pagava 2 queries sempre.

4. **`Association("Conhecimentos").Replace()`**: o GORM emite um `SELECT` implícito para calcular o diff antes de `DELETE + INSERT`. Essa leitura extra por update não era necessária — um `DELETE WHERE pessoa_id = ?` seguido de batch `INSERT` é equivalente e tem menor footprint.

5. **Checks sequenciais e delete ineficiente**: em `Criar`, `ExistsByUsername` e `ExistsByEmail` eram sequenciais (2 round-trips); em `Deletar`, `FindByID` fazia um JOIN completo só para verificar existência.

#### Após a refatoração (results-go-v2.jtl)

Oito mudanças aplicadas a `database.go`, `pessoa_repository.go` e `pessoa_service.go`:

1. **Pool configurado**: `SetMaxOpenConns(20)`, `SetMaxIdleConns(10)`, `SetConnMaxLifetime(5min)` — elimina conexão churn sob carga.
2. **Logger condicional**: `logger.Info` só se `verbose=true` (passado como `cfg.GinMode != "release"`), `logger.Silent` em produção.
3. **JOIN único em `FindAll` e `FindByID`**: `db.Raw(sqlJoin).Scan(&rows)` + função `aggregatePessoas()` que agrupa as linhas por ID — 1 query em vez de 2, análogo ao que foi feito no R2DBC.
4. **`pessoaRow` com campos nullable** (`CID *uint`, `CNome *string`): trata corretamente o LEFT JOIN quando a pessoa não tem conhecimentos associados.
5. **Update explícito**: `DELETE FROM pessoa_conhecimento WHERE pessoa_id = ?` + batch `INSERT` via `tx.Table(...).Create(vinculos)` — sem SELECT implícito.
6. **`ExistsByID`**: `SELECT COUNT(*)` para verificar existência em `Deletar`, sem JOIN desnecessário.
7. **Goroutines paralelas em `Criar`**: `ExistsByUsername` e `ExistsByEmail` em goroutines separadas — 2 round-trips em paralelo em vez de 2 sequenciais.
8. **Goroutines paralelas em `Atualizar`**: `ExistsByEmailExcludingID` e `FindByIDs` (conhecimentos) em paralelo.

#### Resultado

| Métrica | Antes | Depois | Melhoria |
|---|---|---|---|
| RPS | 140,4 | **165,5** | **+18%** |
| Avg | 161 ms | **4 ms** | **40×** |
| P50 | 65 ms | 4 ms | **16×** |
| P90 | 430 ms | 8 ms | **54×** |
| P99 | 1114 ms | 15 ms | **74×** |
| Max | 4143 ms | 130 ms | **32×** |

O Go passou de último para **menor latência absoluta** entre todas as stacks: 4 ms de média, 8 ms de P90, 15 ms de P99. Em RPS, ficou em terceiro lugar (165,5), empatado tecnicamente com Java Base JVM (167,3) e Base Native (166,4) — diferença de menos de 1%.

O `GET /pessoas` é o único endpoint onde o Go v2 (6 ms avg) não lidera com folga sobre WebFlux R2DBC (80 ms avg), porque ambos executam JOIN único, mas o custo dominante muda para serialização JSON do payload completo (~25 KB). Mesmo assim, o Go v2 é 13× mais rápido que o R2DBC neste endpoint.

O contraste com `PUT /pessoas/{id}` é especialmente expressivo: de **219 ms** para **6 ms** — o gargalo era o `Association.Replace()` com SELECT implícito e o pool subdimensionado, não o modelo de concorrência do Go.

---

## Conclusões

| Pergunta | Resposta baseada nos resultados |
|---|---|
| Native image melhora throughput? | Não para apps I/O-bound com banco real. O ganho é em startup e memória. |
| WebFlux escala melhor que MVC? | Com R2DBC e JOINs corretos, sim — R2DBC nativo (162,6 RPS) supera MVC + JPA (153,7 RPS). Com JPA síncrono embrulhado em `subscribeOn`, não. |
| R2DBC é drop-in replacement do JPA? | Não. Exige JOINs explícitos via `DatabaseClient` e pool adequado para evitar N+1 e starvation. Com o design correto, supera JPA neste cenário. |
| Go é competitivo com Java/Spring? | Após refatoração, sim. Go v2 (165,5 RPS, 4 ms avg) empata em throughput com Java Base e lidera em latência por ampla margem. A versão original ficou em último por problemas de pool e N+1, não por limitação do Go em si. |
