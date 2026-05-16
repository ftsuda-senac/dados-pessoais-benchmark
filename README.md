# Dados Pessoais — Showcase Multi-Stack

Repositório de comparação entre diferentes stacks para a mesma API CRUD de gerenciamento de dados pessoais e conhecimentos. Cada módulo implementa **os mesmos endpoints e regras de negócio** com tecnologias distintas.

## Módulos

| Módulo | Stack | Persistência | Concorrência |
|---|---|---|---|
| [`dados-pessoais-base/`](dados-pessoais-base/) | Java 25 · Spring Boot 4 · Spring MVC | JPA + H2 (JDBC) | Bloqueante (servlet) |
| [`dados-pessoais-java/`](dados-pessoais-java/) | Java 25 · Spring Boot 4 · WebFlux | JPA + H2 **ou** R2DBC + H2 | Reativa (Reactor) |
| [`dados-pessoais-kotlin/`](dados-pessoais-kotlin/) | Kotlin · Spring Boot 4 · WebFlux | JPA + H2 **ou** R2DBC + H2 | Reativa (Reactor) |
| [`dados-pessoais-go/`](dados-pessoais-go/) | Go 1.24 · Gin · GORM | PostgreSQL 17 | Goroutines (idiomático) |

### O que cada módulo demonstra

**`dados-pessoais-base`** — ponto de partida: Spring MVC síncrono/bloqueante com JPA e H2. Referência para medir o ganho dos outros perfis.

**`dados-pessoais-java` e `dados-pessoais-kotlin`** — dois perfis de persistência selecionáveis em runtime:
- Perfil **JPA** (padrão): Spring Data JPA + Hibernate 7 + H2 via JDBC. Chamadas bloqueantes envolvidas em `Mono.fromCallable` + `Schedulers.boundedElastic`.
- Perfil **R2DBC**: Spring Data R2DBC + driver r2dbc-h2. I/O totalmente não-bloqueante.

Ambos compilam para **binário nativo GraalVM** (~10-20 min) com imagem Docker distroless baseada em musl libc.

**`dados-pessoais-go`** — implementação idiomática Go: goroutines por request, GORM com PostgreSQL, build Docker multi-stage com imagem distroless (~10 MB). Não há framework reativo — a concorrência é gerenciada nativamente pelo runtime Go.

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

### Base (Spring MVC)
```powershell
cd dados-pessoais-base
./mvnw spring-boot:run
```

### Java (WebFlux + JPA)
```powershell
cd dados-pessoais-java
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=dev"
# R2DBC: adicionar --spring.profiles.active=r2dbc,dev
```

### Kotlin (WebFlux + JPA)
```powershell
cd dados-pessoais-kotlin
./gradlew bootRun --args='--spring.profiles.active=dev'
# R2DBC: --args='--spring.profiles.active=r2dbc,dev'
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
