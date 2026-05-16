# Plano de Implementação — dados-pessoais-base

Spring Boot 4.0.6 · Spring MVC · JPA + H2 · GraalVM Native

## Contexto

Implementação de referência com **Spring MVC puro (bloqueante, sem Reactor)**. Utiliza a mesma API e modelo de domínio dos módulos `dados-pessoais-java` e `dados-pessoais-kotlin`, mas sem WebFlux, sem R2DBC e sem tipos reativos (`Mono`/`Flux`).

O projeto foi gerado via Spring Initializr e já contém `pom.xml` com as dependências corretas. Este plano cobre apenas o que precisa ser **criado ou ajustado**.

---

## Estado inicial (gerado pelo Initializr)

Já existe no `pom.xml`:
- `spring-boot-starter-webmvc`
- `spring-boot-starter-data-jpa`
- `spring-boot-starter-security`
- `spring-boot-starter-validation`
- `spring-boot-h2console`
- `springdoc-openapi-starter-webmvc-ui:3.0.2`
- `com.h2database:h2` (runtime)
- `hibernate-maven-plugin` (enhancement em build-time)
- `native-maven-plugin`
- `spring-boot-maven-plugin`
- Dependências de test para jpa, security, validation e webmvc

Já existe na estrutura:
- `DadosPessoaisApplication.java`
- `application.properties` (apenas `spring.application.name`)
- `DadosPessoaisApplicationTests.java`

---

## Diferenças em relação ao dados-pessoais-java (reativo)

| Aspecto | dados-pessoais-java | dados-pessoais-base |
|---|---|---|
| Web stack | WebFlux (Netty) | Spring MVC (Tomcat) |
| Tipos de retorno dos serviços | `Mono<T>`, `Flux<T>` | `T`, `List<T>` |
| Wrap de chamadas JPA | `Mono.fromCallable` + `boundedElastic` | Chamadas bloqueantes diretas |
| Transações | `TransactionTemplate` (manual, para uso com reativo) | `@Transactional` (declarativo) |
| Exception handler | `Mono<ResponseEntity<ProblemDetail>>` | `ResponseEntity<ProblemDetail>` |
| Testes de serviço | `StepVerifier` + Mockito | AssertJ + Mockito |
| Testes de controller | `WebTestClient` | `MockMvc` |
| ByteBuddy (Hibernate) | Desabilitado (`bytecode.provider=none`) | Enhancement em build-time via `hibernate-maven-plugin` |
| Workaround `spring-webmvc` | Sim (como `runtimeOnly`, para contornar SIGSEGV do GraalVM) | Não necessário (é a stack principal) |
| Profiles de persistência | `jpa` e `r2dbc` | Somente JPA (sem seleção de stack por profile) |
| Modelos R2DBC | `PessoaModel`, `ConhecimentoModel`, `PessoaConhecimentoModel` | Não existem |
| Hints de array para SpringDoc | Sim (`Flux<T>` → `T[]` para SpringDoc WebFlux) | Não necessário |

---

## Fases de implementação

### Fase 1 — Configuração do projeto

- [x] **1.1** Atualizar `pom.xml`:
  - Preencher `<name>dados-pessoais-base</name>` e `<description>Dados Pessoais — Java + Spring MVC + JPA + GraalVM Native</description>`
  - Adicionar `<springdoc.version>3.0.2</springdoc.version>` em `<properties>` e usar `${springdoc.version}` na dependência do SpringDoc (hoje está hardcoded)
  - Configurar `native-maven-plugin` com `<imageName>`, `<buildArgs>` e `<toolchainDetection>false</toolchainDetection>` (hoje está sem configuração — usa defaults)

  Build args a adicionar:
  ```xml
  <buildArg>--no-fallback</buildArg>
  <buildArg>-H:+ReportExceptionStackTraces</buildArg>
  <buildArg>-Dorg.jboss.logging.provider=slf4j</buildArg>
  ```

- [x] **1.2** Criar/atualizar `src/main/resources/application.properties`:
  ```properties
  spring.application.name=dados-pessoais
  spring.datasource.url=jdbc:h2:mem:dadospessoaisdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
  spring.datasource.driver-class-name=org.h2.Driver
  spring.datasource.username=sa
  spring.datasource.password=
  spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
  spring.jpa.hibernate.ddl-auto=create-drop
  spring.sql.init.mode=always
  spring.main.web-application-type=servlet
  ```

- [x] **1.3** Criar `src/main/resources/application-dev.properties` (H2 console + SQL logging):
  ```properties
  spring.h2.console.enabled=true
  spring.h2.console.path=/h2-console
  spring.jpa.show-sql=true
  spring.jpa.properties.hibernate.format_sql=true
  ```

- [x] **1.4** Criar `src/main/resources/data.sql` com carga inicial dos 5 conhecimentos:
  ```sql
  INSERT INTO conhecimento (nome) VALUES ('Java');
  INSERT INTO conhecimento (nome) VALUES ('Kotlin');
  INSERT INTO conhecimento (nome) VALUES ('Spring Boot');
  INSERT INTO conhecimento (nome) VALUES ('Docker');
  INSERT INTO conhecimento (nome) VALUES ('Kubernetes');
  ```

---

### Fase 2 — Modelo de domínio e repositórios

- [x] **2.1** Criar `src/main/java/br/webmobi/dadospessoais/entity/Conhecimento.java`
  - `@Entity @Table(name = "conhecimento")`
  - Campos: `id` (gerado), `nome` (único, not null)
  - Construtor protegido (para JPA) + construtor com args

- [x] **2.2** Criar `src/main/java/br/webmobi/dadospessoais/entity/Pessoa.java`
  - `@Entity @Table(name = "pessoa")`
  - Campos: `id`, `username` (único), `nomeCompleto`, `dataNascimento`, `email` (único), `telefone`, `senha`
  - Relacionamento: `@ManyToMany(fetch = FetchType.EAGER)` para `Conhecimento` via `@JoinTable(name = "pessoa_conhecimento")`

- [x] **2.3** Criar `src/main/java/br/webmobi/dadospessoais/repository/ConhecimentoRepository.java`
  - `JpaRepository<Conhecimento, Long>`

- [x] **2.4** Criar `src/main/java/br/webmobi/dadospessoais/repository/PessoaRepository.java`
  - `JpaRepository<Pessoa, Long>`
  - Métodos adicionais: `existsByUsername(String)`, `existsByEmail(String)`, `existsByEmailAndIdNot(String, Long)`

---

### Fase 3 — DTOs

- [x] **3.1** Criar `src/main/java/br/webmobi/dadospessoais/dto/ConhecimentoResponseDTO.java`
  - `record ConhecimentoResponseDTO(Long id, String nome)`

- [x] **3.2** Criar `src/main/java/br/webmobi/dadospessoais/dto/PessoaResponseDTO.java`
  - `record PessoaResponseDTO(Long id, String username, String nomeCompleto, LocalDate dataNascimento, String email, String telefone, List<ConhecimentoResponseDTO> conhecimentos)`

- [x] **3.3** Criar `src/main/java/br/webmobi/dadospessoais/dto/PessoaRequestDTO.java`
  - `record` com Bean Validation: `@NotBlank`, `@Email`, `@Past` (dataNascimento), `@Size` (senha), `@NotEmpty` (conhecimentoIds)

- [x] **3.4** Criar `src/main/java/br/webmobi/dadospessoais/dto/PessoaUpdateDTO.java`
  - Igual ao `PessoaRequestDTO`, mas sem `username` e `senha`

---

### Fase 4 — Camada de serviço

- [x] **4.1** Criar `src/main/java/br/webmobi/dadospessoais/service/ConhecimentoService.java`
  - Interface com `List<ConhecimentoResponseDTO> listarTodos()`

- [x] **4.2** Criar `src/main/java/br/webmobi/dadospessoais/service/ConhecimentoServiceImpl.java`
  - `@Service`, `@Transactional(readOnly = true)`
  - Implementa `ConhecimentoService`
  - Retorno direto (sem Mono/Flux)

- [x] **4.3** Criar `src/main/java/br/webmobi/dadospessoais/service/PessoaService.java`
  - Interface com: `criar`, `listarTodos`, `buscarPorId`, `atualizar`, `deletar`
  - Retornos: `PessoaResponseDTO`, `List<PessoaResponseDTO>`, `void`

- [x] **4.4** Criar `src/main/java/br/webmobi/dadospessoais/service/PessoaServiceImpl.java`
  - `@Service`, `@Validated`
  - Métodos com `@Transactional` onde necessário
  - Sem `TransactionTemplate` — usa `@Transactional` declarativo
  - Sem `Schedulers.boundedElastic()` — chamadas JPA diretas

---

### Fase 5 — Controllers

- [x] **5.1** Criar `src/main/java/br/webmobi/dadospessoais/controller/ConhecimentoController.java`
  - `@RestController @RequestMapping("/conhecimentos")`
  - `GET /conhecimentos` → `List<ConhecimentoResponseDTO>`

- [x] **5.2** Criar `src/main/java/br/webmobi/dadospessoais/controller/PessoaController.java`
  - `@RestController @RequestMapping("/pessoas")`
  - `POST /pessoas` → 201 Created com `PessoaResponseDTO`
  - `GET /pessoas` → `List<PessoaResponseDTO>`
  - `GET /pessoas/{id}` → `PessoaResponseDTO`
  - `PUT /pessoas/{id}` → `PessoaResponseDTO`
  - `DELETE /pessoas/{id}` → 204 No Content

---

### Fase 6 — Tratamento de erros

- [x] **6.1** Criar `src/main/java/br/webmobi/dadospessoais/exception/RecursoNaoEncontradoException.java`
  - `RuntimeException`

- [x] **6.2** Criar `src/main/java/br/webmobi/dadospessoais/exception/ConflitoException.java`
  - `RuntimeException`

- [x] **6.3** Criar `src/main/java/br/webmobi/dadospessoais/exception/RegraNegocioException.java`
  - `RuntimeException`

- [x] **6.4** Criar `src/main/java/br/webmobi/dadospessoais/exception/GlobalExceptionHandler.java`
  - `@RestControllerAdvice`
  - Usa `ProblemDetail` (RFC 7807) nativo do Spring 6+
  - Sem `Mono` nos retornos — retorna `ResponseEntity<ProblemDetail>` direto
  - Handlers: `ConstraintViolationException` (422), `MethodArgumentNotValidException` (400), `RecursoNaoEncontradoException` (404), `RegraNegocioException` (422), `ConflitoException` (409), `Exception` genérico (500)

---

### Fase 7 — Configurações

- [x] **7.1** Criar `src/main/java/br/webmobi/dadospessoais/config/SecurityConfig.java`
  - `@Configuration @EnableWebSecurity`
  - `SecurityFilterChain`: `permitAll()` para todas as rotas, CSRF desabilitado
  - Mesmo padrão dos outros módulos

- [x] **7.2** Criar `src/main/java/br/webmobi/dadospessoais/config/NativeHints.java`
  - `RuntimeHintsRegistrar`
  - Adaptar do módulo `dados-pessoais-java`, **removendo**:
    - Hints de array `T[]` para SpringDoc WebFlux (`WebFluxSupportConverter` não existe no MVC)
    - Hints de modelos R2DBC (`PessoaModel`, `ConhecimentoModel`, `PessoaConhecimentoModel`)
  - **Mantendo**:
    - Classes `*_$logger` do Hibernate (JBoss Logging)
    - Strategy interfaces do Hibernate
    - `OrmAnnotationDescriptor` classes internas
    - `DialectOverride` declared classes
    - Arrays de event listeners do Hibernate
    - Entidades (`Pessoa`, `Conhecimento`) e DTOs (`PessoaResponseDTO`, `PessoaRequestDTO`, `PessoaUpdateDTO`, `ConhecimentoResponseDTO`)

- [x] **7.3** Criar `src/main/java/br/webmobi/dadospessoais/config/NativeHintsConfig.java`
  - `@Configuration @ImportRuntimeHints(NativeHints.class)`

---

### Fase 8 — Testes

- [x] **8.1** Criar `src/test/java/br/webmobi/dadospessoais/service/PessoaServiceTest.java`
  - `@ExtendWith(MockitoExtension.class)`
  - Testa `PessoaServiceImpl` com repositórios mockados
  - **Sem `StepVerifier`** — usa `assertThat` (AssertJ) e `assertThrows`
  - Cenários: criar com sucesso, username duplicado, email duplicado, conhecimento inexistente, buscar por id inexistente, atualizar com email em uso, deletar inexistente, validação de DTO (data futura)

- [x] **8.2** Criar `src/test/java/br/webmobi/dadospessoais/integration/PessoaControllerTest.java`
  - `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `RestTestClient` (Spring Boot 4)
  - Mesmos 11 cenários do `AbstractPessoaControllerTest` do módulo Java reativo
  - Testa `/conhecimentos` e CRUD completo de `/pessoas`

---

### Fase 9 — Verificação de compilação nativa via Docker

- [x] **9.1** Build e startup via JVM (Dockerfile):
  ```powershell
  cd dados-pessoais-base
  docker build -t dados-pessoais-base:jvm -f Dockerfile .
  docker run --rm -p 8080:8080 dados-pessoais-base:jvm
  ```

- [x] **9.2** Build GraalVM native via Docker (Dockerfile.native):
  ```powershell
  # Builder: ghcr.io/graalvm/native-image-community:25-muslib
  # Flags: --static --libc=musl  →  binário sem dependências dinâmicas
  # Runtime: gcr.io/distroless/static-debian12
  docker build -t dados-pessoais-base:native -f Dockerfile.native .
  ```
  Build concluído em ~12 min. Startup: **0.886s**.

- [x] **9.3** Executar o container nativo e smoke test da API:
  ```powershell
  docker run --rm -p 8080:8080 dados-pessoais-base:native
  # Em outro terminal:
  Invoke-RestMethod http://localhost:8080/conhecimentos
  Invoke-RestMethod http://localhost:8080/pessoas -Method POST -ContentType 'application/json' -Body '{"username":"joao","nomeCompleto":"João Silva","dataNascimento":"1990-01-01","email":"joao@exemplo.com","senha":"secret123","conhecimentoIds":[1]}'
  ```
  Todos os endpoints verificados: GET /conhecimentos, POST/GET/PUT/DELETE /pessoas, retorno 404 para ID inexistente.

---

## Notas técnicas para implementação nativa

### O que NÃO é necessário neste módulo (diferente do dados-pessoais-java)

1. **`spring.jpa.properties.hibernate.bytecode.provider=none`** — O `hibernate-maven-plugin` já faz enhancement em build-time. ByteBuddy não é chamado em runtime.

2. **Workaround `spring-webmvc` como `runtimeOnly`** — `spring-webmvc` é a stack principal (via `spring-boot-starter-webmvc`). O SIGSEGV do GraalVM com `WebMvcSecurityConfiguration` não ocorre pois a classe é alcançável naturalmente.

3. **`spring.main.web-application-type=reactive`** — O padrão para MVC é `servlet`. Nenhum override necessário (apenas declare `servlet` explicitamente para clareza).

4. **Tipos de array `T[]` nos hints de reflexão** — No WebFlux, o SpringDoc usa `WebFluxSupportConverter` que converte `Flux<T>` em `T[]` para geração de schema OpenAPI, exigindo que `T[]` seja registrado para reflexão. No WebMVC, o SpringDoc usa o conversor padrão MVC, sem essa necessidade.

### O que PERMANECE necessário

1. **`NativeHints`** — Hibernate ainda precisa de hints para suas classes internas (`*_$logger`, event listeners em array, strategy interfaces, `OrmAnnotationDescriptor`, `DialectOverride`). Estes são os mesmos do módulo Java reativo.

2. **Entidades e DTOs nos hints** — `Pessoa`, `Conhecimento`, e todos os DTOs precisam de registro de reflexão para serialização Jackson e funcionamento do SpringDoc.

3. **`--no-fallback`** — Garante que o build nativo falhe explicitamente em vez de gerar um binário com fallback para JVM.

---

## Comandos de referência

```powershell
# Todos os testes
cd dados-pessoais-base
./mvnw test

# Teste específico
./mvnw test -Dtest=PessoaServiceTest

# Teste específico de método
./mvnw test "-Dtest=PessoaServiceTest#criar_dadosValidos_retornaDTOCorreto"

# Run via Maven (JVM, perfil dev)
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=dev"

# Build JAR
./mvnw clean package

# Run JAR (perfil dev)
java -jar target/dados-pessoais-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev

# Build nativo
./mvnw clean native:compile -DskipTests
```

**URLs em execução:**
- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- H2 Console (perfil dev): `http://localhost:8080/h2-console` (JDBC: `jdbc:h2:mem:dadospessoaisdb`, usuário: `sa`, senha em branco)
