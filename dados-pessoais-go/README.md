# Dados Pessoais — Go

Implementação em Go da API de gerenciamento de dados pessoais e conhecimentos.
Equivalente funcional dos módulos [`dados-pessoais-java`](../dados-pessoais-java/) e [`dados-pessoais-kotlin`](../dados-pessoais-kotlin/).

## Stack

| Componente | Tecnologia |
|---|---|
| Linguagem | Go 1.24 |
| HTTP framework | [Gin](https://github.com/gin-gonic/gin) v1.10 |
| ORM | [GORM](https://gorm.io) v2 |
| Banco de dados | PostgreSQL 17 |
| Documentação | [swaggo/swag](https://github.com/swaggo/swag) (Swagger UI) |
| Container runtime | Docker + distroless |

## Arquitetura

```
cmd/server/main.go          ← entry point, wiring, graceful shutdown
internal/
├── config/                 ← leitura de variáveis de ambiente
├── domain/                 ← modelos GORM (Pessoa, Conhecimento)
├── dto/                    ← objetos de transferência de dados
├── apperror/               ← tipos de erro de domínio + RFC 7807
├── database/               ← conexão GORM, AutoMigrate, seed
├── repository/             ← interfaces e implementações GORM
├── service/                ← regras de negócio
├── handler/                ← handlers Gin com anotações Swagger
└── router/                 ← registro de rotas
```

Cada camada depende apenas das camadas abaixo via interfaces — repositórios e serviços são injetados como interfaces, facilitando testes unitários com doubles.

## API

Servidor disponível em `http://localhost:8080`.  
Erros retornam `Content-Type: application/problem+json` (RFC 7807).

| Método | Path | Status | Descrição |
|---|---|---|---|
| `GET` | `/conhecimentos` | 200 | Lista todos os conhecimentos |
| `POST` | `/pessoas` | 201 | Cria pessoa |
| `GET` | `/pessoas` | 200 | Lista todas as pessoas |
| `GET` | `/pessoas/:id` | 200 | Busca pessoa por ID |
| `PUT` | `/pessoas/:id` | 200 | Atualiza pessoa (exceto username e senha) |
| `DELETE` | `/pessoas/:id` | 204 | Remove pessoa |
| `GET` | `/health` | 200 | Health check |
| `GET` | `/swagger/*any` | — | Swagger UI |

Swagger UI: `http://localhost:8080/swagger/index.html`

## Pré-requisitos

- [Go 1.24+](https://go.dev/dl/)
- [swag CLI](https://github.com/swaggo/swag) — gerador de documentação Swagger
- [Docker](https://docs.docker.com/get-docker/) + Docker Compose — para rodar o banco e/ou a aplicação em container

Instalar o swag CLI (uma única vez):

```bash
go install github.com/swaggo/swag/cmd/swag@latest
```

## Desenvolvimento local

### 1. Configurar variáveis de ambiente

```bash
cp .env.example .env
```

Edite `.env` conforme necessário. O valor padrão conecta ao PostgreSQL em `localhost:5432`.

### 2. Subir apenas o banco de dados

```bash
docker compose up db -d
```

### 3. Baixar dependências

```bash
go mod tidy
```

### 4. Gerar documentação Swagger e rodar

```bash
make run
# equivalente a: swag init -g cmd/server/main.go -o docs && go run ./cmd/server
```

A aplicação ficará disponível em `http://localhost:8080`.

### Variáveis de ambiente

| Variável | Padrão | Descrição |
|---|---|---|
| `DATABASE_URL` | _(obrigatória)_ | DSN do PostgreSQL |
| `PORT` | `8080` | Porta HTTP |
| `GIN_MODE` | `debug` | Modo do Gin: `debug` ou `release` |

Exemplo de `DATABASE_URL`:
```
postgres://dadospessoais:dadospessoais@localhost:5432/dadospessoaisdb?sslmode=disable
```

## Container Docker

### Build e execução completa (app + banco)

```bash
make docker-up
# equivalente a: docker compose up --build -d
```

Derruba tudo e remove volumes:

```bash
make docker-down
# equivalente a: docker compose down -v
```

### Build manual da imagem

```bash
docker build -t dados-pessoais-go .
```

O Dockerfile usa build multi-stage:
1. **Builder** (`golang:1.24-alpine`) — instala swag, executa `go mod tidy` (gera `go.sum` internamente), gera docs Swagger, compila binário estático com `CGO_ENABLED=0`
2. **Runtime** (`distroless/static-debian12`) — imagem final sem shell, ~10 MB

> O build Docker é **auto-suficiente**: não exige que `go.sum` exista localmente.
> Para desenvolvimento local, é necessário rodar `go mod tidy` antes de `make run` ou `make build`.

## Makefile

| Target | Descrição |
|---|---|
| `make swagger` | Gera/atualiza `docs/` a partir das anotações nos handlers |
| `make run` | Gera docs e sobe a aplicação com `go run` |
| `make build` | Gera docs e compila o binário em `bin/server` |
| `make test` | Roda todos os testes |
| `make docker-up` | Build da imagem e sobe todos os containers |
| `make docker-down` | Para e remove containers e volumes |

## Testes

```bash
make test
# equivalente a: go test ./...
```

## Dados iniciais

Ao iniciar, a aplicação executa um seed que cria 5 conhecimentos caso ainda não existam:

| ID | Nome |
|---|---|
| 1 | Java |
| 2 | Kotlin |
| 3 | Python |
| 4 | JavaScript |
| 5 | TypeScript |

## Exemplo de uso

### Criar pessoa

```bash
curl -X POST http://localhost:8080/pessoas \
  -H "Content-Type: application/json" \
  -d '{
    "username": "joao.silva",
    "nomeCompleto": "João Silva",
    "dataNascimento": "1990-05-20",
    "email": "joao@exemplo.com",
    "senha": "secreta123",
    "conhecimentoIds": [1, 3]
  }'
```

### Listar conhecimentos

```bash
curl http://localhost:8080/conhecimentos
```

### Buscar pessoa por ID

```bash
curl http://localhost:8080/pessoas/1
```

### Atualizar pessoa

```bash
curl -X PUT http://localhost:8080/pessoas/1 \
  -H "Content-Type: application/json" \
  -d '{
    "nomeCompleto": "João Silva Atualizado",
    "dataNascimento": "1990-05-20",
    "email": "joao.novo@exemplo.com",
    "conhecimentoIds": [1, 2, 3]
  }'
```

### Remover pessoa

```bash
curl -X DELETE http://localhost:8080/pessoas/1
```
