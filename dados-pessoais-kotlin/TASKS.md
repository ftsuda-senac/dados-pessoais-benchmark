# Plano: CRUD Dados Pessoais — Kotlin + WebFlux + JPA + GraalVM Native

## Contexto

Projeto Spring Boot 4.0.5 / Kotlin 2.2.21 / Java 24 scaffoldado, ainda sem lógica de negócio.
Objetivo: implementar CRUD de `Pessoa` com lista de `Conhecimento` (ManyToMany), usando WebFlux como camada HTTP e JPA + H2 como persistência.
Compilação nativa via GraalVM é requisito desde o início.

## Decisões Fixadas

| Ponto | Decisão |
|---|---|
| Username | Imutável após criação — ignorado no PUT |
| Senha no UPDATE | Não faz parte do PUT (sem endpoint de senha nesta versão) |
| H2 Console | Ativo apenas no perfil `dev` via `application-dev.properties` |
| Telefone | Sem validação de formato |
| Password | Armazenado em plain text (segurança fora do escopo) |
| Lombok | Dependência mantida no build, não utilizada no código |
| Paginação | Sem paginação — listas completas |
| Busca extra | Nenhum endpoint extra além do CRUD básico |

---

## Estrutura de Arquivos a Criar/Modificar

```
build.gradle.kts                                              (modificar)
settings.gradle.kts                                           (modificar — nome do projeto)
src/main/resources/
  application.properties                                      (modificar)
  application-dev.properties                                  (criar — H2 console)
  data.sql                                                    (criar — seed Conhecimentos)
src/main/kotlin/br/webmobi/dadospessoais/
  DadosPessoaisApplication.kt                                 (renomear + mover pacote)
  config/
    SecurityConfig.kt                                         (criar)
  entity/
    Conhecimento.kt                                           (criar)
    Pessoa.kt                                                 (criar)
  dto/
    ConhecimentoResponseDTO.kt                                (criar)
    PessoaRequestDTO.kt                                       (criar — inclui senha)
    PessoaUpdateDTO.kt                                        (criar — sem username, sem senha)
    PessoaResponseDTO.kt                                      (criar — sem senha)
    ~~ErroResponse.kt~~                                       (removido — substituído por ProblemDetail)
  repository/
    ConhecimentoRepository.kt                                 (criar)
    PessoaRepository.kt                                       (criar)
  exception/
    RecursoNaoEncontradoException.kt                          (criar — HTTP 404)
    RegraNegocioException.kt                                  (criar — HTTP 422)
    ConflitoException.kt                                      (criar — HTTP 409)
    GlobalExceptionHandler.kt                                 (criar — @RestControllerAdvice)
  service/
    ConhecimentoService.kt                                    (criar)
    PessoaService.kt                                          (criar — validações aqui)
  controller/
    ConhecimentoController.kt                                 (criar)
    PessoaController.kt                                       (criar)
src/test/kotlin/br/webmobi/dadospessoais/
  DadosPessoaisApplicationTests.kt                            (renomear + mover pacote)
  service/
    PessoaServiceTest.kt                                      (criar — testes unitários)
```

---

## Status das Fases

| Fase | Descrição | Status |
|---|---|---|
| 1 | Reestruturação do Projeto | ✅ Concluída |
| 2 | Configurações | ✅ Concluída |
| 3 | Seed de Dados | ✅ Concluída |
| 4 | Camada de Entidades | ✅ Concluída |
| 5 | Camada de DTOs | ✅ Concluída |
| 6 | Camada de Repositório | ✅ Concluída |
| 7 | Exceções e Handler Global | ✅ Concluída |
| 8 | Camada de Serviço | ✅ Concluída |
| 9 | Camada de Controller | ✅ Concluída |
| 10 | Configuração GraalVM Native | ✅ Concluída |
| 11 | Testes | ✅ Concluída |
| 12 | Perfil R2DBC | ✅ Concluída |
| 13 | Testes de Integração HTTP | ✅ Concluída |

---

## Atividades Detalhadas

### Fase 1 — Reestruturação do Projeto ✅

**1.1 — Renomear pacote base**
- Deletar `src/main/kotlin/br/webmobi/exemplo_kotlin/ExemploKotlinApplication.kt`
- Criar `src/main/kotlin/br/webmobi/dadospessoais/DadosPessoaisApplication.kt`
  com `package br.webmobi.dadospessoais`
- Idem para o arquivo de teste
- Atualizar `settings.gradle.kts`: `rootProject.name = "dados-pessoais"`

**1.2 — Atualizar `build.gradle.kts`**
- Adicionar plugin GraalVM Native:
  ```kotlin
  id("org.graalvm.buildtools.native") version "0.10.4"
  ```
  > Verificar versão em https://graalvm.github.io/native-build-tools/latest/gradle-plugin.html

---

### Fase 2 — Configurações ✅

**2.1 — `application.properties`**
```properties
spring.application.name=dados-pessoais

# H2
spring.datasource.url=jdbc:h2:mem:dadospessoaisdb;DB_CLOSE_DELAY=-1
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

# JPA
spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create
spring.jpa.defer-datasource-initialization=true
spring.sql.init.mode=always
```

**2.2 — `application-dev.properties`**
```properties
# H2 Console (apenas perfil dev — não funciona em native)
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
```

**2.3 — `SecurityConfig.kt`**
- `@Configuration` com `@EnableWebFluxSecurity` que configura `SecurityWebFilterChain` com `anyExchange().permitAll()`

---

### Fase 3 — Seed de Dados ✅

**3.1 — `data.sql`**
```sql
INSERT INTO conhecimento (nome) VALUES ('Java');
INSERT INTO conhecimento (nome) VALUES ('Kotlin');
INSERT INTO conhecimento (nome) VALUES ('Spring Boot');
INSERT INTO conhecimento (nome) VALUES ('React');
INSERT INTO conhecimento (nome) VALUES ('Angular');
```
> IDs gerados automaticamente. `spring.jpa.defer-datasource-initialization=true`
> garante que o schema Hibernate seja criado antes deste arquivo rodar.

---

### Fase 4 — Camada de Entidades ✅

**4.1 — `Conhecimento.kt`**
```
@Entity @Table(name = "conhecimento")
- id: Long  → @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
- nome: String  → @Column(nullable = false, unique = true)
```

**4.2 — `Pessoa.kt`**
```
@Entity @Table(name = "pessoa")
- id: Long  → @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
- username: String  → @Column(nullable = false, unique = true)
- nomeCompleto: String  → @Column(nullable = false)
- dataNascimento: LocalDate  → @Column(nullable = false)
- email: String  → @Column(nullable = false, unique = true)
- telefone: String?  → @Column
- senha: String  → @Column(nullable = false)
- conhecimentos: MutableSet<Conhecimento>  → @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "pessoa_conhecimento",
               joinColumns = [JoinColumn("pessoa_id")],
               inverseJoinColumns = [JoinColumn("conhecimento_id")])
```
> `FetchType.EAGER` para evitar problemas de lazy proxy em contexto
> reactive/transacional e em imagem nativa GraalVM.

---

### Fase 5 — Camada de DTOs ✅

**5.1 — `ConhecimentoResponseDTO`**: `id: Long, nome: String`

**5.2 — `PessoaRequestDTO`** (criação) — com anotações Bean Validation:
- `@NotBlank` → `username`, `nomeCompleto`, `email`, `senha`
- `@Email` → `email`
- `@NotNull` + `@PastOrPresent` → `dataNascimento`
- `@NotEmpty` → `conhecimentoIds: List<Long>`
- `telefone: String?` — sem validação de formato

**5.3 — `PessoaUpdateDTO`** (atualização) — com anotações Bean Validation:
- `@NotBlank` → `nomeCompleto`, `email`
- `@Email` → `email`
- `@NotNull` + `@PastOrPresent` → `dataNascimento`
- `@NotEmpty` → `conhecimentoIds: List<Long>`
- Sem `username` (imutável) e sem `senha` (fora do escopo)

> **Nota sobre `@field:`**: todas as anotações usam o prefixo `@field:` para garantir
> que o Jakarta Bean Validation as encontre no campo gerado pelo Kotlin. O projeto já tem
> `-Xannotation-default-target=param-property`, mas `@field:` é explícito e sem ambiguidade.

**5.4 — `PessoaResponseDTO`**:
`id, username, nomeCompleto, dataNascimento, email, telefone, conhecimentos: List<ConhecimentoResponseDTO>`
> Sem `senha` na resposta

**5.5 — ~~`ErroResponse`~~ → substituído por `ProblemDetail` (RFC 7807)**:
Respostas de erro usam `org.springframework.http.ProblemDetail` (Spring 6+):
- `title` — descrição curta do tipo de erro
- `status` — código HTTP
- `detail` — mensagem detalhada
- `timestamp` — propriedade customizada via `setProperty`
- `Content-Type: application/problem+json` — definido automaticamente pelo Spring

---

### Fase 6 — Camada de Repositório ✅

**6.1 — `ConhecimentoRepository`**
```kotlin
interface ConhecimentoRepository : JpaRepository<Conhecimento, Long>
```

**6.2 — `PessoaRepository`**
```kotlin
interface PessoaRepository : JpaRepository<Pessoa, Long> {
    fun existsByUsername(username: String): Boolean
    fun existsByEmail(email: String): Boolean
    fun existsByEmailAndIdNot(email: String, id: Long): Boolean
}
```

---

### Fase 7 — Exceções e Handler Global ✅

**7.1 — Exceções customizadas**
- `RecursoNaoEncontradoException(message)` → HTTP 404
- `RegraNegocioException(message)` → HTTP 422
- `ConflitoException(message)` → HTTP 409

**7.2 — `GlobalExceptionHandler`**
```kotlin
@RestControllerAdvice
class GlobalExceptionHandler {
    // ConstraintViolationException (@Valid/@Validated no Service) → 422
    // RecursoNaoEncontradoException → 404
    // RegraNegocioException → 422
    // ConflitoException → 409
    // Exception genérica → 500
}
```
> `ConstraintViolationException` (Bean Validation no service) é diferente de
> `WebExchangeBindException` (Bean Validation no controller). Ambas precisam de handler.

---

### Fase 8 — Camada de Serviço ✅

#### Padrão de integração WebFlux + JPA

Todas as chamadas JPA são envolvidas em:
```kotlin
Mono.fromCallable { /* operação JPA bloqueante */ }
    .subscribeOn(Schedulers.boundedElastic())
```
Para Flux (listas):
```kotlin
Mono.fromCallable { repository.findAll() }
    .subscribeOn(Schedulers.boundedElastic())
    .flatMapMany { Flux.fromIterable(it) }
```

**8.1 — `ConhecimentoService`**
- `listarTodos(): Flux<ConhecimentoResponseDTO>`

**8.2 — `PessoaService`**
- Anotada com `@Validated` (Spring) — cria proxy CGLIB para intercepção de `@Valid`
- `criar(@Valid dto: PessoaRequestDTO): Mono<PessoaResponseDTO>`
- `listarTodos(): Flux<PessoaResponseDTO>`
- `buscarPorId(id: Long): Mono<PessoaResponseDTO>`
- `atualizar(id: Long, @Valid dto: PessoaUpdateDTO): Mono<PessoaResponseDTO>`
- `deletar(id: Long): Mono<Void>`

**Divisão de responsabilidades no PessoaService:**
| Validação | Responsável |
|---|---|
| Campos obrigatórios, formato de email, data futura | Bean Validation (`@Valid` + anotações no DTO) |
| Username único, email único | Service (checks no repositório → `ConflitoException`) |
| IDs de conhecimento existem no banco | Service (`buscarConhecimentos` → `RegraNegocioException`) |
| Recurso não encontrado | Service (`findById` → `RecursoNaoEncontradoException`) |

> **Conflito GraalVM Native**: `@Validated` gera proxy CGLIB. Spring Boot AOT registra
> automaticamente os proxies de beans `@Validated`, mas validators customizados futuros
> precisarão de hints manuais em `reflect-config.json`.
>
> **Conflito WebFlux**: `ConstraintViolationException` é lançada sincronamente antes do
> `Mono` ser construído. O `GlobalExceptionHandler` a captura com HTTP 422.


---

### Fase 9 — Camada de Controller ✅

**9.1 — `ConhecimentoController`**
```
GET  /conhecimentos     → Flux<ConhecimentoResponseDTO>  (200)
```

**9.2 — `PessoaController`**
```
POST   /pessoas          → Mono<PessoaResponseDTO>        (201)
GET    /pessoas          → Flux<PessoaResponseDTO>        (200)
GET    /pessoas/{id}     → Mono<PessoaResponseDTO>        (200)
PUT    /pessoas/{id}     → Mono<PessoaResponseDTO>        (200)
DELETE /pessoas/{id}     → Mono<Void>                    (204)
```

---

### Fase 10 — Configuração GraalVM Native ✅ Concluída

**10.1 — Plugin no `build.gradle.kts`**
- Adicionar bloco `nativeBuild {}` se necessário (Spring Boot AOT geralmente configura automaticamente)
- Spring Boot AOT (`bootBuildImage` / `nativeCompile`) gera `reflect-config.json` e demais hints via processamento em tempo de build

**10.2 — Pontos de atenção para native**
- `allOpen` para `@Entity`, `@MappedSuperclass`, `@Embeddable` já está configurado no `build.gradle.kts` ✓
- `kotlin("plugin.jpa")` já configurado (gera construtores no-arg para entities) ✓
- `FetchType.EAGER` no ManyToMany evita geração de proxy lazy em runtime ✓
- H2 in-memory funciona em native — console desabilitado fora do perfil `dev` ✓

**10.3 — Comandos de build**
```bash
# Rodar em modo JVM com H2 console
./gradlew bootRun --args='--spring.profiles.active=dev'

# Compilar imagem nativa local (requer GraalVM JDK 24 instalado)
./gradlew nativeCompile

# Criar imagem Docker nativa
./gradlew bootBuildImage
```

---

### Fase 11 — Testes ✅ Concluída

**11.1 — `PessoaServiceTest`**
- Testes unitários das validações de negócio
- Mockar `PessoaRepository` e `ConhecimentoRepository`
- Cobrir: username duplicado, email duplicado, data futura, IDs de conhecimento inexistentes, pesquisa 404

**11.2 — `DadosPessoaisApplicationTests`**
- Teste de carregamento do contexto Spring (`contextLoads`)

---

### Fase 13 — Testes de Integração HTTP ✅ Concluída

Testes de integração com `@SpringBootTest(RANDOM_PORT)` + `WebTestClient` cobrindo todos os
endpoints dos dois perfis a partir do mesmo código-base.

#### Estrutura

```
src/test/kotlin/br/webmobi/dadospessoais/integration/
  AbstractPessoaControllerTest.kt   (11 testes — base reutilizável)
  PessoaControllerJpaTest.kt        (herda AbstractPessoaControllerTest; perfil JPA)
  PessoaControllerR2dbcTest.kt      (herda AbstractPessoaControllerTest; @ActiveProfiles("r2dbc"))
```

#### Decisões técnicas

| Ponto | Decisão |
|---|---|
| Isolamento de banco | Cada classe usa um banco H2 isolado via `@TestPropertySource` (testdb_jpa / testdb_r2dbc) para evitar conflito de seed data entre contextos |
| Independência entre testes | `suffix = UUID` por instância (JUnit 5 cria nova instância por método) — usernames e emails únicos sem necessidade de `@Transactional` |
| `@AutoConfigureWebTestClient` | Pacote Spring Boot 4.x: `org.springframework.boot.webtestclient.autoconfigure` (não mais em `spring-boot-test-autoconfigure`) |
| Assertivas | `jsonPath` com filtros `[?(@.field == 'value')]` para verificações robustas e independentes de ordenação |

**Resultado:** `./gradlew test` — 32 testes, 0 falhas (1 contextLoads + 9 unitários + 11 JPA + 11 R2DBC).

---

## Observações Técnicas

- **Jackson 3.x**: `build.gradle.kts` já usa `tools.jackson.module:jackson-module-kotlin`
  (groupId Jackson 3.x, compatível com Spring Boot 4.x)
- **springdoc 3.0.2**: Verificar se há versão atualizada compatível com Spring Boot 4.x
  em https://springdoc.org no início da implementação
- **Versão do plugin native**: Confirmar versão de `org.graalvm.buildtools.native`
  compatível com Spring Boot 4.0.5 antes de adicionar ao build
- **`@Transactional`**: Services JPA devem ser anotados com `@Transactional`
  (importar `org.springframework.transaction.annotation.Transactional`,
  não `jakarta.transaction.Transactional`) para compatibilidade com Spring proxy

---

### Fase 12 — Perfil R2DBC ✅ Concluída

Implementação alternativa de serviços e repositórios usando Spring Data R2DBC (nativo não-bloqueante),
ativada pelo perfil `r2dbc`. A pilha JPA permanece inalterada como implementação padrão.

#### Decisões fixadas nesta fase

| Ponto | Decisão |
|---|---|
| Ativação | Perfil Spring `r2dbc` (`--spring.profiles.active=r2dbc`) |
| Banco de dados | H2 in-memory via R2DBC (`r2dbc:h2:mem:///dadospessoaisdb`) |
| Schema | `schema.sql` com `IF NOT EXISTS` (harmless no perfil JPA) |
| ManyToMany | Gerenciado manualmente via tabela `pessoa_conhecimento` com PK sintética |
| Transações | `TransactionalOperator` (reativo) em vez de `PlatformTransactionManager` (bloqueante) |
| GraalVM | Pacote `model` adicionado ao scan do `NativeHints.kt` (Padrão 6) |

#### Arquivos criados/modificados

```
build.gradle.kts                                              (adicionar deps R2DBC)
src/main/resources/
  schema.sql                                                  (criar — DDL para R2DBC)
  application-r2dbc.properties                                (criar — exclusões auto-config JPA/JDBC)
src/main/kotlin/br/webmobi/dadospessoais/
  service/
    PessoaService.kt                                          (converter de classe para interface)
    ConhecimentoService.kt                                    (converter de classe para interface)
    PessoaServiceJpaImpl.kt                                   (renomeado de PessoaService + @Profile("!r2dbc"))
    ConhecimentoServiceJpaImpl.kt                             (renomeado de ConhecimentoService + @Profile("!r2dbc"))
    PessoaServiceR2dbcImpl.kt                                 (criar — @Profile("r2dbc"))
    ConhecimentoServiceR2dbcImpl.kt                           (criar — @Profile("r2dbc"))
  model/
    PessoaModel.kt                                            (criar — entidade R2DBC flat)
    ConhecimentoModel.kt                                      (criar — entidade R2DBC flat)
    PessoaConhecimentoModel.kt                                (criar — join table com PK sintética)
  repository/
    PessoaR2dbcRepository.kt                                  (criar — R2dbcRepository<PessoaModel>)
    ConhecimentoR2dbcRepository.kt                            (criar — R2dbcRepository<ConhecimentoModel>)
    PessoaConhecimentoRepository.kt                           (criar — findByPessoaId, deleteByPessoaId)
  config/
    R2dbcConfig.kt                                            (criar — @Profile("r2dbc") + @EnableR2dbcRepositories)
    NativeHints.kt                                            (adicionar pacote model ao Padrão 6)
```

#### Comandos de execução

```bash
# Perfil JPA (padrão, sem flag)
./gradlew bootRun

# Perfil R2DBC
./gradlew bootRun --args='--spring.profiles.active=r2dbc'

# Build nativo (ambos os perfis incluídos no binário; perfil selecionado em runtime)
./gradlew nativeCompile
```

#### Correções aplicadas

1. `spring.autoconfigure.exclude` em ambos os `.properties` corrigido com nomes Spring Boot 4.x
   (confirmados por inspeção dos JARs — os nomes 3.x eram ignorados silenciosamente). Ver ADR 7.4.

2. `R2dbcMappingContext.isForceQuote = false` em `R2dbcConfig` para resolver `bad SQL grammar`
   gerado pelo driver r2dbc-h2 com identificadores entre aspas. Ver ADR 7.5.

**Resultado:** CRUD completo validado com perfil R2DBC em execução. `./gradlew test` — 10 testes, 0 falhas.

---

## Ordem de Implementação

```
1.1 → 1.2 → 2.1 → 2.2 → 2.3 → 3.1
→ 4.1 → 4.2
→ 5.1 → 5.2 → 5.3 → 5.4 → 5.5
→ 6.1 → 6.2
→ 7.1 → 7.2
→ 8.1 → 8.2
→ 9.1 → 9.2
→ 10.1 → 10.2
→ 11.1 → 11.2
```

Verificação após cada fase: `./gradlew compileKotlin` deve passar sem erros antes de avançar.
Verificação final: `./gradlew bootRun --args='--spring.profiles.active=dev'` + testes manuais via Swagger UI em `http://localhost:8080/swagger-ui.html`.
