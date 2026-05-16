# dados-pessoais-base

API REST de cadastro de pessoas construída com **Spring Boot 4**, **Spring MVC** (servlet stack, I/O bloqueante) e **Spring Data JPA**. Suporta compilação para **binário nativo GraalVM** via Docker.

Este módulo é a variante MVC pura do repositório showcase de Spring Boot 4 com GraalVM Native Image. Os outros módulos (`dados-pessoais-java` e `dados-pessoais-kotlin`) usam WebFlux + R2DBC.

---

## Tecnologias

| Camada | Tecnologia |
|--------|-----------|
| Linguagem | Java 25 |
| Framework | Spring Boot 4.0.6 / Spring Framework 7 |
| Web | Spring MVC (Tomcat) |
| Persistência | Spring Data JPA + Hibernate 7 |
| Banco de dados | H2 (in-memory) |
| Segurança | Spring Security (permitAll) |
| Documentação | SpringDoc OpenAPI 3.0.2 |
| Build | Maven (Maven Wrapper) |
| Native Image | GraalVM Native Image 25 (musl, estático) |

---

## Pré-requisitos

| Para rodar | Requisito |
|-----------|-----------|
| JVM (Maven) | JDK 25 |
| JVM (Docker) | Docker |
| Native (Docker) | Docker |

---

## Executando a aplicação

### Via Maven (JVM)

```powershell
# Perfil padrão
./mvnw spring-boot:run

# Perfil dev (ativa H2 console e log SQL)
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=dev"
```

### Via JAR (JVM)

```powershell
./mvnw clean package -DskipTests
java -jar target/dados-pessoais-0.0.1-SNAPSHOT.jar
java -jar target/dados-pessoais-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev
```

### Via Docker (JVM)

```powershell
docker build -t dados-pessoais-base:jvm -f Dockerfile .
docker run --rm -p 8080:8080 dados-pessoais-base:jvm
```

### Via Docker (GraalVM Native Image)

```powershell
docker build -t dados-pessoais-base:native -f Dockerfile.native .
docker run --rm -p 8080:8080 dados-pessoais-base:native
```

> A compilação nativa leva entre 10 e 20 minutos na primeira execução (download de imagem + análise estática). Execuções subsequentes reutilizam o cache de camadas Docker.

---

## URLs em execução

| Recurso | URL |
|---------|-----|
| API | `http://localhost:8080` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` |
| H2 Console | `http://localhost:8080/h2-console` _(perfil `dev` apenas)_ |

**H2 Console** — configuração de conexão:

| Campo | Valor |
|-------|-------|
| JDBC URL | `jdbc:h2:mem:dadospessoaisdb` |
| User Name | `sa` |
| Password | _(em branco)_ |

---

## API

Respostas de erro seguem o formato **RFC 7807 Problem+JSON** (`application/problem+json`).

### Conhecimentos

Pré-populados na inicialização: Java, Kotlin, Python, JavaScript, TypeScript.

| Método | Path | Status | Descrição |
|--------|------|--------|-----------|
| `GET` | `/conhecimentos` | 200 | Lista todos os conhecimentos |

**Resposta `GET /conhecimentos`:**

```json
[
  { "id": 1, "nome": "Java" },
  { "id": 2, "nome": "Kotlin" }
]
```

---

### Pessoas

| Método | Path | Status | Descrição |
|--------|------|--------|-----------|
| `POST` | `/pessoas` | 201 | Cria uma pessoa |
| `GET` | `/pessoas` | 200 | Lista todas as pessoas |
| `GET` | `/pessoas/{id}` | 200 | Busca pessoa por ID |
| `PUT` | `/pessoas/{id}` | 200 | Atualiza uma pessoa |
| `DELETE` | `/pessoas/{id}` | 204 | Remove uma pessoa |

**`POST /pessoas` — corpo da requisição:**

```json
{
  "username": "joao",
  "nomeCompleto": "João Silva",
  "dataNascimento": "1990-05-15",
  "email": "joao@exemplo.com",
  "telefone": "+55 11 99999-0000",
  "senha": "secret123",
  "conhecimentoIds": [1, 2]
}
```

> `telefone` é opcional. `dataNascimento` deve ser uma data passada ou presente. `conhecimentoIds` deve conter IDs existentes.

**`PUT /pessoas/{id}` — corpo da requisição:**

```json
{
  "nomeCompleto": "João Silva Atualizado",
  "dataNascimento": "1990-05-15",
  "email": "joao@exemplo.com",
  "telefone": null,
  "conhecimentoIds": [1, 3]
}
```

**Resposta de pessoa (201/200):**

```json
{
  "id": 1,
  "username": "joao",
  "nomeCompleto": "João Silva",
  "dataNascimento": "1990-05-15",
  "email": "joao@exemplo.com",
  "telefone": null,
  "conhecimentos": [
    { "id": 1, "nome": "Java" },
    { "id": 2, "nome": "Kotlin" }
  ]
}
```

**Códigos de erro:**

| Status | Situação |
|--------|----------|
| 404 | Pessoa ou conhecimento não encontrado |
| 409 | `username` ou `email` já cadastrado |
| 422 | Violação de regra de negócio (data futura, conhecimento inválido) ou falha de validação |

---

## Testes

```powershell
# Todos os testes (unitários + integração)
./mvnw test

# Apenas testes unitários de serviço
./mvnw test -Dtest=PessoaServiceTest

# Apenas testes de integração (controller)
./mvnw test -Dtest=PessoaControllerTest

# Um método específico
./mvnw test "-Dtest=PessoaServiceTest#criar_dadosValidos_retornaDTOCorreto"
```

Relatório HTML: `target/surefire-reports/` ou abra `target/site/surefire-report.html`.

| Suite | Classe | Testes |
|-------|--------|--------|
| Unitário | `PessoaServiceTest` | 9 |
| Integração | `PessoaControllerTest` | 11 |

Os testes de integração usam `RestTestClient` (Spring Boot 4 / Spring Framework 7) com banco H2 isolado em memória.

---

## Perfis

| Perfil | Ativação | Efeito |
|--------|----------|--------|
| _(padrão)_ | nenhum | JPA + H2, sem console |
| `dev` | `--spring.profiles.active=dev` | Habilita H2 console e log SQL formatado |

---

## Estrutura do projeto

```
src/main/java/br/webmobi/dadospessoais/
├── DadosPessoaisApplication.java
├── config/
│   ├── NativeHints.java          # RuntimeHintsRegistrar para GraalVM
│   ├── NativeHintsConfig.java
│   └── SecurityConfig.java       # permitAll, CSRF desabilitado
├── controller/
│   ├── ConhecimentoController.java
│   └── PessoaController.java
├── dto/
│   ├── ConhecimentoResponseDTO.java
│   ├── PessoaRequestDTO.java
│   ├── PessoaResponseDTO.java
│   └── PessoaUpdateDTO.java
├── entity/
│   ├── Conhecimento.java
│   └── Pessoa.java               # @ManyToMany EAGER via pessoa_conhecimento
├── exception/
│   ├── ConflitoException.java
│   ├── GlobalExceptionHandler.java
│   ├── RecursoNaoEncontradoException.java
│   └── RegraNegocioException.java
├── repository/
│   ├── ConhecimentoRepository.java
│   └── PessoaRepository.java
└── service/
    ├── ConhecimentoService.java
    ├── ConhecimentoServiceImpl.java
    ├── PessoaService.java
    └── PessoaServiceImpl.java    # @Validated + @Transactional declarativo
```

---

## Notas sobre GraalVM Native Image

### O que esta versão NÃO precisa (diferente do módulo reativo)

- **`spring.jpa.properties.hibernate.bytecode.provider=none`** — o `hibernate-maven-plugin` já faz enhancement em build-time; ByteBuddy não é acionado em runtime.
- **`spring-webmvc` como `runtimeOnly`** — é a stack principal, sem workaround de SIGSEGV.
- **Hints de array `T[]` para DTOs** — o SpringDoc WebMVC não usa `WebFluxSupportConverter`; não há conversão `Flux<T> → T[]`.

### O que ainda é necessário

`NativeHints.java` registra os seguintes padrões que o AOT do Spring Boot não cobre automaticamente para Hibernate 7.x:

1. Classes `*_$logger` do JBoss Logging em `org.hibernate`
2. Implementações das interfaces de estratégia do Hibernate (naming, identifier generator, etc.)
3. Classes internas de `org.hibernate.boot.models.annotations.internal` (proxies de anotações JPA)
4. `DialectOverride` com `DECLARED_CLASSES` (para mapeamento de overrides por dialect)
5. Tipos array `T[]` dos event listeners do Hibernate (usado por `EventListenerGroupImpl`)
6. Entidades e DTOs da aplicação (serialização Jackson + schema SpringDoc)

### Build Docker nativo

O `Dockerfile.native` usa compilação **estática com musl libc**:

```
Builder:  ghcr.io/graalvm/native-image-community:25-muslib
Flags:    --static --libc=musl
Runtime:  gcr.io/distroless/static-debian12
```

O binário resultante não tem dependências de bibliotecas compartilhadas e pode rodar em qualquer imagem Linux, incluindo `distroless/static` (sem shell, sem libc).
