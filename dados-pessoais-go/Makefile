BINARY := bin/server

.PHONY: swagger run build test docker-up docker-down

swagger:
	swag init -g cmd/server/main.go -o docs

run: swagger
	go run ./cmd/server

build: swagger
	CGO_ENABLED=0 go build -ldflags='-s -w' -o $(BINARY) ./cmd/server

test:
	go test ./...

docker-up:
	docker compose up --build -d

docker-down:
	docker compose down -v
