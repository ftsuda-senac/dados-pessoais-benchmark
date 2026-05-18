# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository Overview

This is a showcase repository comparing different technology stacks for the same CRUD application ("Dados Pessoais" — personal data/skills). It contains **four independent modules** plus a base reference:

- **`dados-pessoais-base/`** — Java + Maven + Spring Boot 4.0.6 + Spring MVC + JPA (blocking) + GraalVM native
- **`dados-pessoais-kotlin/`** — Kotlin + Gradle 9 + Spring Boot 4.0.5 + WebFlux + R2DBC/JPA + GraalVM native
- **`dados-pessoais-java/`** — Java + Maven + Spring Boot 4.0.6 + WebFlux + R2DBC/JPA + GraalVM native
- **`dados-pessoais-go/`** — Go 1.24 + Gin + GORM + PostgreSQL + Docker
- **`dados-pessoais-quarkus/`** — Java 25 + Maven + Quarkus 3.22.3 + RESTEasy Reactive + Hibernate Reactive + Panache + PostgreSQL + GraalVM native

Each module is self-contained with its own build files. There is no parent POM or root Gradle build.

## Build & Run Commands

### Go Module (`dados-pessoais-go/`)

```powershell
# Instalar swag CLI (uma única vez)
go install github.com/swaggo/swag/cmd/swag@latest

# Baixar dependências e gerar go.sum
go mod tidy

# Gerar documentação Swagger + rodar (desenvolvimento local)
make run

# Compilar binário
make build   # gera bin/server

# Subir app + PostgreSQL em containers
make docker-up

# Derrubar containers e remover volumes
make docker-down
```

Variáveis de ambiente obrigatórias: `DATABASE_URL` (DSN PostgreSQL).  
Exemplo: `postgres://dadospessoais:dadospessoais@localhost:5432/dadospessoais?sslmode=disable`

O Docker Compose sobe PostgreSQL 17 + app. O build Docker é auto-suficiente (não requer `go.sum` local).

### Kotlin Module (`dados-pessoais-kotlin/`)

```powershell
# Build JVM JAR
./gradlew bootJar

# Build GraalVM native binary (~10-20 min, requires GraalVM JDK 25)
./gradlew nativeCompile

# Run via Gradle (JVM)
./gradlew bootRun --args='--spring.profiles.active=dev'

# Run built JAR
java -jar build/libs/dados-pessoais-0.0.1-SNAPSHOT.jar

# Run native binary
./build/native/nativeCompile/dados-pessoais
```

### Java Module (`dados-pessoais-java/`)

```powershell
# Build JVM JAR
./mvnw clean package

# Build GraalVM native binary
./mvnw clean native:compile

# Run via Maven (JVM)
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=dev"

# Run built JAR
java -jar target/dados-pessoais-0.0.1-SNAPSHOT.jar
```

### Quarkus Module (`dados-pessoais-quarkus/`)

```powershell
# Dev mode (hot reload + Dev Services auto-starts PostgreSQL container)
./mvnw quarkus:dev

# Build JVM fast-jar
./mvnw package -DskipTests

# Run JVM fast-jar
java -jar target/quarkus-app/quarkus-run.jar

# Build GraalVM native binary (~10-20 min, requires GraalVM/Mandrel JDK 25)
./mvnw package -DskipTests -Dnative

# Run native binary
./target/dados-pessoais-0.0.1-SNAPSHOT-runner

# Docker: JVM — docker compose --profile jvm up -d
# Docker: Native — docker compose --profile native up -d
```

Swagger UI: `http://localhost:8080/q/swagger-ui`

Dev Services: running `quarkus:dev` without a configured datasource URL triggers
automatic provisioning of a PostgreSQL container via Testcontainers (requires Docker).

## Testing

### Go Module

```powershell
make test
# equivalente a: go test ./...
```

Frameworks: pacote `testing` padrão do Go.

### Kotlin Module

```powershell
./gradlew test                                                          # all tests
./gradlew test --tests "br.webmobi.dadospessoais.service.PessoaServiceTest"  # single class
```

Test report: `build/reports/tests/test/index.html`
Frameworks: JUnit 5 + Mockk + Reactor's StepVerifier

### Java Module

```powershell
./mvnw test                              # all tests
./mvnw test -Dtest=PessoaServiceTest     # single class
./mvnw test "-Dtest=PessoaServiceTest#testCreateSuccess"  # single method
```

Frameworks: JUnit 5 + Mockito + StepVerifier

## Architecture

### Go Module Architecture (`dados-pessoais-go/`)

Camadas internas em `internal/`: `config` → `domain` → `dto` + `apperror` → `database` → `repository` → `service` → `handler` → `router`. Cada camada depende apenas das inferiores via interfaces Go.

**Persistência**: GORM v2 + PostgreSQL 17. `AutoMigrate` cria/atualiza o schema ao iniciar. Seed automático de 5 conhecimentos via `FirstOrCreate`.

**Concorrência**: Go idiomático padrão — cada request HTTP roda em sua própria goroutine gerenciada pelo servidor. Não há Mono/Flux; o código lê de forma síncrona.

**Erros**: tipos de domínio `NotFoundError` / `ConflictError` / `BusinessError` mapeados para RFC 7807 `application/problem+json` com `Content-Type` correto.

**GORM many2many**: `Pessoa` ↔ `Conhecimento` via tabela `pessoa_conhecimento`.
- Criar: `Omit("Conhecimentos.*").Create(p)` — insere só a tabela de junção, não faz upsert nos conhecimentos existentes
- Atualizar: `Association("Conhecimentos").Replace(novos)` em transação
- Deletar: `Association("Conhecimentos").Clear()` antes de `Delete(p)`

**Swagger UI**: `http://localhost:8080/swagger/index.html` (gerado por swaggo/swag via anotações nos handlers)

**Docker**: multi-stage build — `golang:1.24-alpine` (builder) + `distroless/static-debian12` (runtime, ~10 MB, sem shell).

### Quarkus Module Architecture (`dados-pessoais-quarkus/`)

Pacote raiz `br.webmobi.dadospessoais`: `entity` → `repository` → `service` → `resource` + `exception`.

**Persistência**: Hibernate Reactive 2.x + Panache + reactive-pg-client (Vert.x). Totalmente não-bloqueante — todas as operações retornam `Uni<T>` (Mutiny). Sem R2DBC; usa o driver Vert.x nativo para PostgreSQL.

**Transações**: `@WithTransaction` nos métodos de escrita (cria sessão + transação reativa). `@WithSession` nos métodos de leitura (sessão sem commit automático).

**REST**: RESTEasy Reactive (JAX-RS). Recursos declarados com `@Path`, `@GET`, `@POST`, etc. Retornam `Uni<T>` — RESTEasy Reactive adapta ao loop de eventos Vert.x automaticamente.

**Erros**: `@ServerExceptionMapper` por tipo de exceção (RESTEasy Reactive) em vez de `@RestControllerAdvice`. Respostas RFC 7807 via `Response.type("application/problem+json")`.

**Validação**: `@Valid` nos parâmetros de request body. `ConstraintViolationException` capturada pelo mapper → 422. Quarkus Hibernate Validator integra automaticamente com RESTEasy Reactive.

**Dev Services**: no modo `quarkus:dev`, o Quarkus inicia automaticamente um container PostgreSQL via Testcontainers quando nenhuma URL está configurada — sem necessidade de H2 ou Docker manual.

**Native image**: Mandrel builder (`quay.io/quarkus/ubi-quarkus-mandrel-builder-image:jdk-25`) com `--static --libc=musl` → binário estático sem dependências dinâmicas. Runtime: `distroless/static-debian12` (igual aos outros módulos). Quarkus realiza análise AOT em tempo de build, eliminando a necessidade de `RuntimeHintsRegistrar` manual para a maioria dos casos.

**Swagger UI**: `http://localhost:8080/q/swagger-ui` (SmallRye OpenAPI).

### Dual-Stack Persistence (Java/Kotlin)

Each module supports two mutually-exclusive persistence modes selected by Spring profile:

- **JPA profile (default)** — Spring Data JPA + Hibernate 7.x + H2 via JDBC. Blocking calls are wrapped with `Mono.fromCallable { ... }.subscribeOn(Schedulers.boundedElastic())` to avoid blocking the reactive event loop.
- **R2DBC profile** — activate with `--spring.profiles.active=r2dbc`. Uses Spring Data R2DBC with the r2dbc-h2 driver for fully non-blocking I/O.

Service implementations are profile-gated: `@Profile("!r2dbc")` for JPA, `@Profile("r2dbc")` for R2DBC. Both profiles share the same controller and DTO layers.

### Domain Model

- `Pessoa` (Person) — username, full name, birth date, email, password hash, list of skills
- `Conhecimento` (Skill/Knowledge) — tags like Java, Kotlin, Spring Boot
- Many-to-many join: `pessoa_conhecimento` table

Initial data (5 skills) is seeded from `data.sql` on startup.

### API

Server runs on `http://localhost:8080`. Error responses use RFC 7807 Problem+JSON (`application/problem+json`).

| Method | Path | Description |
|--------|------|-------------|
| GET | `/conhecimentos` | List all skills |
| POST | `/pessoas` | Create person (returns 201) |
| GET | `/pessoas` | List all persons |
| GET | `/pessoas/{id}` | Get person by ID |
| PUT | `/pessoas/{id}` | Update person |
| DELETE | `/pessoas/{id}` | Delete person (returns 204) |

Swagger UI: `http://localhost:8080/swagger-ui.html`
H2 Console (dev profile): `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:mem:dadospessoaisdb`, user: `sa`, no password)

### GraalVM Native Image — Key Workarounds

These are documented in detail in `dados-pessoais-kotlin/ADR.md`:

1. **Reflection hints** — `NativeHintsConfig` (Kotlin) / `NativeHints` + `NativeHintsConfig` (Java) manually register Hibernate internals, DTOs, and entity array types that GraalVM's closed-world analysis misses.

2. **`spring-webmvc` as `runtimeOnly`/`optional` dependency** — Spring Security unconditionally registers `WebMvcSecurityConfiguration` reflection hints even in WebFlux apps. Without `spring-webmvc` on the classpath during native compilation, GraalVM crashes with SIGSEGV. Adding it as runtime-only makes the class visible during analysis but excludes MVC code from the final binary.

3. **`spring.jpa.properties.hibernate.bytecode.provider=none`** — Disables ByteBuddy, which is incompatible with GraalVM native image.

4. **Static musl libc build** — Docker native builds use `--static --libc=musl` with `ghcr.io/graalvm/native-image-community:25-muslib` builder and `gcr.io/distroless/static-debian12` runtime to avoid shared library dependencies.

5. **`spring.main.web-application-type=reactive`** — Explicit override needed because `spring-webmvc` presence would otherwise cause Spring to auto-detect a servlet context.

### Spring Security

Security is configured to allow all requests (`permitAll`) with CSRF disabled. It's present structurally but not enforcing authentication.

## Profiles Summary

| Profile | Activation | Effect |
|---------|-----------|--------|
| (default) | `--spring.profiles.active=jpa` or none | JPA + JDBC + H2 |
| `r2dbc` | `--spring.profiles.active=r2dbc` | R2DBC + non-blocking H2 |
| `dev` | `--spring.profiles.active=dev` | Enables H2 console at `/h2-console` |
