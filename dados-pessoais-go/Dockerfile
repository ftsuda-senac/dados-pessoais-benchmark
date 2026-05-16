# Stage 1: build
FROM golang:1.24-alpine AS builder
WORKDIR /app

# Instala swag (binário fica em /go/bin, que já está no PATH da imagem)
RUN go install github.com/swaggo/swag/cmd/swag@latest

# Copia go.mod e todos os fontes antes do tidy para que as importações
# sejam resolvidas corretamente e go.sum seja gerado no próprio container
COPY go.mod ./
COPY . .

# Resolve dependências e gera go.sum (não requer go.sum pré-existente)
RUN go mod tidy

# Gera documentação Swagger
RUN swag init -g cmd/server/main.go -o docs

RUN CGO_ENABLED=0 GOOS=linux go build -ldflags='-s -w' -o server ./cmd/server

# Stage 2: runtime mínimo (sem shell, ~10 MB)
FROM gcr.io/distroless/static-debian12
COPY --from=builder /app/server /server
EXPOSE 8080
ENTRYPOINT ["/server"]
