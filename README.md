# Dados Pessoais — Showcase Multi-Stack

Repositório de comparação entre diferentes stacks para a mesma API CRUD de gerenciamento de dados pessoais e conhecimentos. Cada módulo implementa **os mesmos endpoints e regras de negócio** com tecnologias distintas.

## Módulos

| Módulo | Stack | Persistência | Concorrência |
|---|---|---|---|
| [`dados-pessoais-base/`](dados-pessoais-base/) | Java 25 · Spring Boot 4 · Spring MVC | JPA · PostgreSQL (padrão) ou H2 | Bloqueante (servlet) |
| [`dados-pessoais-java/`](dados-pessoais-java/) | Java 25 · Spring Boot 4 · WebFlux | JPA ou R2DBC · PostgreSQL (padrão) ou H2 | Reativa (Reactor) |
| [`dados-pessoais-kotlin/`](dados-pessoais-kotlin/) | Kotlin · Spring Boot 4 · WebFlux | JPA ou R2DBC · PostgreSQL (padrão) ou H2 | Reativa (Reactor) |
| [`dados-pessoais-go/`](dados-pessoais-go/) | Go 1.24 · Gin · GORM | PostgreSQL 17 | Goroutines (idiomático) |
| [`dados-pessoais-quarkus/`](dados-pessoais-quarkus/) | Java 25 · Quarkus 3.22.3 · RESTEasy Reactive | Hibernate Reactive + Panache · PostgreSQL | Reativa (Mutiny / Vert.x) |

### O que cada módulo demonstra

**`dados-pessoais-base`** — ponto de partida: Spring MVC síncrono/bloqueante com JPA. Referência para medir o ganho dos outros perfis. PostgreSQL por padrão; H2 em memória com `-Ph2 --spring.profiles.active=h2`.

**`dados-pessoais-java` e `dados-pessoais-kotlin`** — acesso e banco configuráveis de forma independente:
- Banco: **PostgreSQL** (padrão, via Docker) ou **H2** em memória (`-Ph2` / `-Pdb=h2`)
- Acesso **JPA** (padrão): Spring Data JPA + Hibernate 7 + JDBC. Chamadas bloqueantes envolvidas em `Mono.fromCallable` + `Schedulers.boundedElastic`.
- Acesso **R2DBC** (`--spring.profiles.active=r2dbc`): Spring Data R2DBC. I/O totalmente não-bloqueante.

Ambos compilam para **binário nativo GraalVM** (~10-20 min, requer GraalVM JDK 25) com imagem Docker distroless baseada em musl libc.

**`dados-pessoais-go`** — implementação idiomática Go: goroutines por request, GORM com PostgreSQL, build Docker multi-stage com imagem distroless (~10 MB). Não há framework reativo — a concorrência é gerenciada nativamente pelo runtime Go.

**`dados-pessoais-quarkus`** — Quarkus com Hibernate Reactive + Panache e driver Vert.x nativo para PostgreSQL. Totalmente não-bloqueante com Mutiny (`Uni<T>`). Em modo de desenvolvimento (`quarkus:dev`), o Dev Services sobe um container PostgreSQL automaticamente via Testcontainers — sem configuração manual. Compila para binário nativo GraalVM com Mandrel e imagem distroless.

## API

Todos os módulos expõem os mesmos endpoints em `http://localhost:8080`:

| Método | Path | Status | Descrição |
|---|---|---|---|
| `GET` | `/conhecimentos` | 200 | Lista todos os conhecimentos |
| `POST` | `/pessoas` | 201 | Cria pessoa |
| `GET` | `/pessoas` | 200 | Lista todas as pessoas |
| `GET` | `/pessoas/{id}` | 200 | Busca pessoa por ID |
| `PUT` | `/pessoas/{id}` | 200 | Atualiza pessoa |
| `DELETE` | `/pessoas/{id}` | 204 | Remove pessoa |

Erros retornam `application/problem+json` (RFC 7807) em todos os módulos.

**Swagger UI**:
- Spring (base/java/kotlin): `http://localhost:8080/swagger-ui.html`
- Go: `http://localhost:8080/swagger/index.html`
- Quarkus: `http://localhost:8080/q/swagger-ui`

## Domínio

- **Pessoa** — username, nome completo, data de nascimento, e-mail, telefone (opcional), senha, lista de conhecimentos
- **Conhecimento** — tags como Java, Kotlin, Python, JavaScript, TypeScript
- Relacionamento many-to-many via tabela `pessoa_conhecimento`
- 5 conhecimentos pré-carregados ao iniciar (seed)

## Load Tests

O diretório [`load-tests/`](load-tests/) contém um plano JMeter reutilizável para comparar o desempenho de todas as implementações sob carga.

```powershell
cd load-tests

# Exemplo: testar o módulo Go
jmeter -n -t load-test.jmx -Jtag=go -l results/go.jtl
```

Ver [`load-tests/README.md`](load-tests/README.md) para detalhes de execução e geração de relatórios HTML.

## Outros arquivos

| Arquivo | Descrição |
|---|---|
| [`EXEMPLOS-FUNCIONALIDADES.md`](EXEMPLOS-FUNCIONALIDADES.md) | Receitas de implementação adicionais para os módulos Spring (mensageria JMS/Kafka, etc.) |
| [`CLAUDE.md`](CLAUDE.md) | Instruções para o Claude Code sobre este repositório |

## Início rápido por módulo

### Base (Spring MVC + JPA)

```powershell
cd dados-pessoais-base

# Banco isolado (cenários PostgreSQL)
docker compose up postgres -d

# ── PostgreSQL + JPA ──────────────────────────────────────────
./mvnw spring-boot:run
./mvnw clean native:compile
./target/dados-pessoais

# ── H2 + JPA ─────────────────────────────────────────────────
./mvnw spring-boot:run -Ph2 "-Dspring-boot.run.arguments=--spring.profiles.active=h2"
./mvnw clean native:compile -Ph2
./target/dados-pessoais --spring.profiles.active=h2

# ── Docker Compose (PostgreSQL + app) ─────────────────────────
docker compose --profile jpa up --build -d        # JVM + JPA
docker compose --profile native up --build -d     # Native + JPA
```

### Java e Kotlin (WebFlux) — matriz de combinações

Os módulos `dados-pessoais-java` e `dados-pessoais-kotlin` suportam **8 combinações** de banco × acesso × runtime:

| Banco | Acesso | Runtime | Perfil Maven / Gradle | Perfil Spring |
|---|---|---|---|---|
| PostgreSQL | JPA | JVM ou Native | padrão | — |
| PostgreSQL | R2DBC | JVM ou Native | padrão | `r2dbc` |
| H2 | JPA | JVM ou Native | `-Ph2` / `-Pdb=h2` | `h2` |
| H2 | R2DBC | JVM ou Native | `-Ph2` / `-Pdb=h2` | `r2dbc,h2` |

> Console H2: adicione `,dev` ao perfil Spring (ex.: `h2,dev`) — disponível em `/h2-console`.  
> Native: requer GraalVM JDK 25 instalado localmente; ou use os Dockerfiles de build nativo.  
> `r2dbc,h2`: a ordem importa — `h2` deve vir depois de `r2dbc` para sobrescrever a URL do banco.

### Java (WebFlux + JPA/R2DBC)

```powershell
cd dados-pessoais-java

# Banco isolado (cenários PostgreSQL)
docker compose up postgres -d

# ── PostgreSQL + JPA ──────────────────────────────────────────
./mvnw spring-boot:run
./mvnw clean native:compile
./target/dados-pessoais

# ── PostgreSQL + R2DBC ────────────────────────────────────────
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=r2dbc"
./mvnw clean native:compile -Dspring.profiles.active=r2dbc
./target/dados-pessoais --spring.profiles.active=r2dbc

# ── H2 + JPA ─────────────────────────────────────────────────
./mvnw spring-boot:run -Ph2 "-Dspring-boot.run.arguments=--spring.profiles.active=h2"
./mvnw clean native:compile -Ph2
./target/dados-pessoais --spring.profiles.active=h2

# ── H2 + R2DBC ───────────────────────────────────────────────
./mvnw spring-boot:run -Ph2 "-Dspring-boot.run.arguments=--spring.profiles.active=r2dbc,h2"
./mvnw clean native:compile -Ph2 -Dspring.profiles.active=r2dbc
./target/dados-pessoais --spring.profiles.active=r2dbc,h2

# ── Docker Compose (PostgreSQL + app) ─────────────────────────
docker compose --profile jpa up --build -d                          # JVM + JPA
docker compose --profile r2dbc up --build -d                        # JVM + R2DBC
docker compose --profile native up --build -d                       # Native + JPA
docker compose --profile native-r2dbc up --build -d                 # Native + R2DBC
```

### Kotlin (WebFlux + JPA/R2DBC)

```powershell
cd dados-pessoais-kotlin

# Banco isolado (cenários PostgreSQL)
docker compose up postgres -d

# ── PostgreSQL + JPA ──────────────────────────────────────────
./gradlew bootRun
./gradlew nativeCompile
./build/native/nativeCompile/dados-pessoais

# ── PostgreSQL + R2DBC ────────────────────────────────────────
./gradlew bootRun --args='--spring.profiles.active=r2dbc'
./gradlew nativeCompile -Dspring.profiles.active=r2dbc
./build/native/nativeCompile/dados-pessoais --spring.profiles.active=r2dbc

# ── H2 + JPA ─────────────────────────────────────────────────
./gradlew bootRun -Pdb=h2 --args='--spring.profiles.active=h2'
./gradlew nativeCompile -Pdb=h2
./build/native/nativeCompile/dados-pessoais --spring.profiles.active=h2

# ── H2 + R2DBC ───────────────────────────────────────────────
./gradlew bootRun -Pdb=h2 --args='--spring.profiles.active=r2dbc,h2'
./gradlew nativeCompile -Pdb=h2 -Dspring.profiles.active=r2dbc
./build/native/nativeCompile/dados-pessoais --spring.profiles.active=r2dbc,h2

# ── Docker Compose (PostgreSQL + app) ─────────────────────────
docker compose --profile jpa up --build -d                          # JVM + JPA
docker compose --profile r2dbc up --build -d                        # JVM + R2DBC
docker compose --profile native up --build -d                       # Native + JPA
docker compose --profile native-r2dbc up --build -d                 # Native + R2DBC
```

### Quarkus (Hibernate Reactive + Panache)

```powershell
cd dados-pessoais-quarkus

# ── Modo dev (hot reload + PostgreSQL automático via Dev Services) ────────────
# Requer Docker em execução. O Quarkus inicia um container PostgreSQL sozinho.
./mvnw quarkus:dev             # http://localhost:8080  |  Swagger: /q/swagger-ui

# ── PostgreSQL externo (subir só o banco) ─────────────────────────────────────
docker compose up postgres -d

# ── JVM (fast-jar) ────────────────────────────────────────────────────────────
./mvnw package -DskipTests
java -jar target/quarkus-app/quarkus-run.jar

# ── Nativo local (~10-20 min, requer GraalVM/Mandrel JDK 25) ─────────────────
./mvnw package -DskipTests -Dnative
./target/dados-pessoais-0.0.1-SNAPSHOT-runner

# ── Docker Compose (PostgreSQL + app) ─────────────────────────────────────────
docker compose --profile jvm up --build -d      # JVM
docker compose --profile native up --build -d   # Native (build dentro do container)
```

### Go

```powershell
cd dados-pessoais-go
docker compose up db -d        # sobe só o PostgreSQL
cp .env.example .env
go mod tidy
make run                       # http://localhost:8080
# Ou tudo em container: make docker-up
```
