# Dados Pessoais

CRUD de pessoas e conhecimentos usando Spring Boot 4 + Kotlin + WebFlux + JPA + H2.
Suporta compilação para imagem nativa via GraalVM.

## Stack

| | |
|---|---|
| Linguagem | Kotlin 2.2.21 |
| Framework | Spring Boot 4.0.5 |
| HTTP | WebFlux (Netty) |
| Persistência | Spring Data JPA + Hibernate + H2 |
| Segurança | Spring Security (permitAll — sem autenticação) |
| Documentação | SpringDoc OpenAPI 3 |
| Build | Gradle 9 + GraalVM Native Build Tools |
| Java | 25 |

## Pré-requisitos

- **JDK 25** para builds locais
- **Docker** para builds em container

## Testes

```bash
# Todos os testes
./gradlew test

# Apenas testes unitários do serviço
./gradlew test --tests "br.webmobi.dadospessoais.service.PessoaServiceTest"

# Apenas teste de contexto Spring
./gradlew test --tests "br.webmobi.dadospessoais.DadosPessoaisApplicationTests"
```

O relatório HTML fica em `build/reports/tests/test/index.html`.

## Build e execução local — JVM

```bash
# Compilar
./gradlew bootJar

# Executar (perfil padrão)
java -jar build/libs/dados-pessoais-0.0.1-SNAPSHOT.jar

# Executar com perfil dev (habilita H2 Console)
java -jar build/libs/dados-pessoais-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev

# Ou via Gradle (recompila + sobe)
./gradlew bootRun --args='--spring.profiles.active=dev'
```

## Build e execução local — Nativo

Requer GraalVM JDK 25 com `native-image` instalado.

```bash
# Compilar para binário nativo (~10-20 min)
./gradlew nativeCompile

# Executar
./build/native/nativeCompile/dados-pessoais

# Executar com perfil dev
./build/native/nativeCompile/dados-pessoais --spring.profiles.active=dev
```

## Docker — JVM

Usa `eclipse-temurin:25-jdk`. Não requer JDK na máquina local.

```bash
# Build da imagem
docker build -t dados-pessoais:jvm .

# Executar
docker run -p 8080:8080 dados-pessoais:jvm

# Executar com perfil dev
docker run -p 8080:8080 -e SPRING_PROFILES_ACTIVE=dev dados-pessoais:jvm
```

## Docker — Nativo

Usa `ghcr.io/graalvm/native-image-community:25-muslib` para compilar (build estático com musl) e `gcr.io/distroless/static-debian12` como runtime.
Build lento (~10-20 min); imagem final ~60 MB sem JVM.

```bash
# Build da imagem
docker build -f Dockerfile.native -t dados-pessoais:native .

# Executar
docker run -p 8080:8080 dados-pessoais:native
```

## API

A aplicação sobe em `http://localhost:8080`.

### Conhecimentos

| Método | Endpoint | Descrição | Status |
|---|---|---|---|
| GET | `/conhecimentos` | Lista todos os conhecimentos | 200 |

### Pessoas

| Método | Endpoint | Descrição | Status |
|---|---|---|---|
| POST | `/pessoas` | Cria pessoa | 201 |
| GET | `/pessoas` | Lista todas as pessoas | 200 |
| GET | `/pessoas/{id}` | Busca pessoa por ID | 200 |
| PUT | `/pessoas/{id}` | Atualiza pessoa (username imutável) | 200 |
| DELETE | `/pessoas/{id}` | Remove pessoa | 204 |

Respostas de erro seguem o formato RFC 7807 (`application/problem+json`).

### Exemplo — criar pessoa

```bash
curl -s -X POST http://localhost:8080/pessoas \
  -H "Content-Type: application/json" \
  -d '{
    "username": "joao",
    "nomeCompleto": "João Silva",
    "dataNascimento": "1990-05-20",
    "email": "joao@example.com",
    "senha": "secret",
    "conhecimentoIds": [1, 2]
  }' | jq
```

## Documentação interativa (Swagger UI)

```
http://localhost:8080/swagger-ui.html
```

## H2 Console (perfil `dev`)

```
http://localhost:8080/h2-console
JDBC URL: jdbc:h2:mem:dadospessoaisdb
Usuário:  sa
Senha:    (vazio)
```

Dados carregados automaticamente ao iniciar:

| ID | Nome |
|---|---|
| 1 | Java |
| 2 | Kotlin |
| 3 | Spring Boot |
| 4 | React |
| 5 | Angular |
