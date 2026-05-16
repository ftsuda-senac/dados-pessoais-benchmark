# Plano: CRUD Dados Pessoais — Java + WebFlux + JPA + GraalVM Native

## Contexto

Port do projeto Kotlin `dados-pessoais-kotlin-reactive-native` para Java puro, substituindo
Gradle por Maven. O comportamento funcional é idêntico: CRUD de `Pessoa` com lista de
`Conhecimento` (ManyToMany), WebFlux como camada HTTP, dois perfis de persistência (JPA e
R2DBC), compilação nativa via GraalVM.

Projeto de referência: `../dados-pessoais-kotlin-reactive-native`
Spring Boot: 4.0.6 · Java: 25 · Maven (wrapper incluído)

---

## Diferenças Java vs Kotlin

### Build

| Aspecto | Kotlin | Java |
|---|---|---|
| Build tool | Gradle 9 + plugins Kotlin | Maven 3 + `spring-boot-starter-parent` |
| Alvo JVM | JVM_24 (limitação Kotlin 2.2.x) | Java 25 direto |
| Entidades abertas | Plugin `allOpen` + `plugin.jpa` | Classes Java já são abertas; construtor no-arg explícito |
| Reflexão Kotlin | `kotlin-reflect`, `jackson-module-kotlin`, `reactor-kotlin-extensions`, `kotlinx-coroutines-reactor` | Não necessário |
| GraalVM plugin | `id("org.graalvm.buildtools.native")` em `build.gradle.kts` | `native-maven-plugin` em `pom.xml` |

### Linguagem

| Aspecto | Kotlin | Java |
|---|---|---|
| Data classes (DTOs) | `data class PessoaRequestDTO(...)` | `record PessoaRequestDTO(...)` — Java 16+ |
| Modelos R2DBC | `data class PessoaModel(...)` com `.copy()` | Classe com construtor all-args + construtor sem id; "copy" = `new PessoaModel(id, ...)` explícito |
| Entidades JPA | `@Entity` + plugin no-arg + allOpen | `@Entity` com construtor `protected` no-arg + getters/setters manuais |
| Extension functions | `fun Pessoa.toResponseDTO()` | Método privado: `PessoaResponseDTO toResponseDTO(Pessoa p)` |
| Lambdas reativos | `Mono.fromCallable { ... }` (bloco) | `Mono.fromCallable(() -> ...)` (lambda) |
| Null safety | `?` + `?.` + `!!` | null explícito + checagem manual com `!= null` |
| String templates | `"username '${dto.username}'"` | `"username '" + dto.username() + "'"` |
| `@Valid` em interfaces | Direto no parâmetro da interface | Na implementação (`@Validated` no impl, `@Valid` nos parâmetros) |
| Mocking em testes | `mockk` + `every { } returns` | `Mockito.mock()` + `when().thenReturn()` |
| `TransactionManager` mock | `mockk(relaxed = true)` — auto-stub void e retornos | Stub manual: `when(tm.getTransaction(any())).thenReturn(mock(TransactionStatus.class))` |

### Anotações de Validação em Records Java

Em Kotlin, usava-se `@field:NotBlank`. Em Java Records, as anotações vão diretamente nos
componentes — o compilador as propaga para o campo:

```java
public record PessoaRequestDTO(
    @NotBlank String username,
    @NotNull @PastOrPresent LocalDate dataNascimento,
    @NotBlank @Email String email,
    @NotEmpty List<Long> conhecimentoIds
) {}
```

---

## Decisões Fixadas (idênticas ao projeto Kotlin)

| Ponto | Decisão |
|---|---|
| Username | Imutável após criação — ignorado no PUT |
| Senha no UPDATE | Não faz parte do PUT |
| H2 Console | Ativo apenas no perfil `dev` |
| Telefone | Sem validação de formato |
| Password | Armazenado em plain text |
| Paginação | Sem paginação — listas completas |

---

## Estrutura de Arquivos a Criar

```
pom.xml                                                         ✅ concluído
src/main/resources/
  application.properties                                        ✅ concluído
  application-dev.properties                                    ✅ concluído
  application-r2dbc.properties                                  ✅ concluído
  data.sql                                                      ✅ concluído
  schema.sql                                                    ✅ concluído
src/main/java/br/webmobi/dadospessoais/
  DadosPessoaisApplication.java                                 ✅ já existe (scaffolding correto)
  config/
    SecurityConfig.java                                         ✅ concluído
    NativeHintsConfig.java                                      ✅ concluído
    NativeHints.java                                            ✅ concluído
    R2dbcConfig.java                                            ✅ concluído
  entity/
    Conhecimento.java                                           ✅ concluído
    Pessoa.java                                                 ✅ concluído
  model/
    ConhecimentoModel.java                                      ✅ concluído
    PessoaModel.java                                            ✅ concluído
    PessoaConhecimentoModel.java                                ✅ concluído
  dto/
    ConhecimentoResponseDTO.java                                ✅ concluído
    PessoaRequestDTO.java                                       ✅ concluído
    PessoaUpdateDTO.java                                        ✅ concluído
    PessoaResponseDTO.java                                      ✅ concluído
  repository/
    ConhecimentoRepository.java                                 ✅ concluído
    PessoaRepository.java                                       ✅ concluído
    ConhecimentoR2dbcRepository.java                            ✅ concluído
    PessoaR2dbcRepository.java                                  ✅ concluído
    PessoaConhecimentoR2dbcRepository.java                      ✅ concluído
  service/
    ConhecimentoService.java                                    ✅ concluído
    PessoaService.java                                          ✅ concluído
    ConhecimentoServiceJpaImpl.java                             ✅ concluído
    ConhecimentoServiceR2dbcImpl.java                           ✅ concluído
    PessoaServiceJpaImpl.java                                   ✅ concluído
    PessoaServiceR2dbcImpl.java                                 ✅ concluído
  controller/
    ConhecimentoController.java                                 ✅ concluído
    PessoaController.java                                       ✅ concluído
  exception/
    RecursoNaoEncontradoException.java                          ✅ concluído
    RegraNegocioException.java                                  ✅ concluído
    ConflitoException.java                                      ✅ concluído
    GlobalExceptionHandler.java                                 ✅ concluído
src/test/java/br/webmobi/dadospessoais/
  DadosPessoaisApplicationTests.java                           ✅ concluído
  service/
    PessoaServiceTest.java                                      ✅ concluído
  integration/
    AbstractPessoaControllerTest.java                           ✅ concluído
    PessoaControllerJpaTest.java                                ✅ concluído
    PessoaControllerR2dbcTest.java                              ✅ concluído
```

---

## Status das Fases

| Fase | Descrição | Status |
|---|---|---|
| 0 | pom.xml completo | ✅ Concluída |
| 1 | Configurações e resources | ✅ Concluída |
| 2 | Entidades JPA | ✅ Concluída |
| 3 | Modelos R2DBC | ✅ Concluída |
| 4 | DTOs (records) | ✅ Concluída |
| 5 | Repositórios | ✅ Concluída |
| 6 | Exceções e handler global | ✅ Concluída |
| 7 | Serviços — JPA | ✅ Concluída |
| 8 | Serviços — R2DBC | ✅ Concluída |
| 9 | Controllers | ✅ Concluída |
| 10 | Config: Security, R2dbc, NativeHints | ✅ Concluída |
| 11 | Testes unitários (Mockito) | ✅ Concluída |
| 12 | Testes de integração HTTP | ✅ Concluída |
| 13 | Compilação nativa GraalVM | ⬜ Pendente |

---

## Atividades Detalhadas

### Fase 0 — pom.xml ✅ Concluída

Dependências adicionadas em relação ao scaffolding inicial:
- `spring-boot-starter-actuator`
- `spring-boot-starter-data-jpa`
- `spring-boot-starter-data-r2dbc` (era `starter-r2dbc` no scaffolding — corrigido)
- `spring-boot-starter-security`
- `springdoc-openapi-starter-webflux-ui:3.0.2`
- `r2dbc-h2` (runtime)
- `spring-webmvc` (runtime — workaround GraalVM, ver ADR do projeto Kotlin)
- Testes: actuator-test, data-jpa-test, security-test
- Plugin: `native-maven-plugin` (equivalente ao `org.graalvm.buildtools.native` do Gradle)
- Plugin: `maven-compiler-plugin` com `annotationProcessorPaths` para config-processor

---

### Fase 1 — Configurações e Resources

**1.1 — `application.properties`** (substituir o atual que tem só o nome da app)

Conteúdo idêntico ao projeto Kotlin:
```properties
spring.application.name=dados-pessoais

spring.datasource.url=jdbc:h2:mem:dadospessoaisdb;DB_CLOSE_DELAY=-1
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create
spring.jpa.defer-datasource-initialization=true
spring.jpa.properties.hibernate.bytecode.provider=none

spring.sql.init.mode=always

spring.main.web-application-type=reactive

# Exclui pilha R2DBC no perfil padrão (JPA)
spring.autoconfigure.exclude=\
  org.springframework.boot.r2dbc.autoconfigure.R2dbcAutoConfiguration,\
  org.springframework.boot.r2dbc.autoconfigure.R2dbcInitializationAutoConfiguration,\
  org.springframework.boot.r2dbc.autoconfigure.R2dbcTransactionManagerAutoConfiguration,\
  org.springframework.boot.data.r2dbc.autoconfigure.DataR2dbcAutoConfiguration,\
  org.springframework.boot.data.r2dbc.autoconfigure.DataR2dbcRepositoriesAutoConfiguration
```

> **Atenção Spring Boot 4.x:** Os nomes de auto-configuração mudaram de pacote em relação
> ao Boot 3.x. Exclusões com nomes 3.x são silenciosamente ignoradas. Ver ADR 7.4 no projeto
> Kotlin para a lista completa com os nomes corretos.

**1.2 — `application-dev.properties`**
```properties
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
```

**1.3 — `application-r2dbc.properties`** (conteúdo idêntico ao projeto Kotlin)

**1.4 — `data.sql`** (seed de 5 conhecimentos — idêntico ao projeto Kotlin)

**1.5 — `schema.sql`** (DDL com IF NOT EXISTS — idêntico ao projeto Kotlin)

---

### Fase 2 — Entidades JPA

Em Java, classes são abertas por padrão — não é necessário `allOpen`. O JPA exige construtor
no-arg; usa-se `protected` para não expor publicamente. Getters e setters são explícitos.

**2.1 — `Conhecimento.java`**
```java
@Entity
@Table(name = "conhecimento")
public class Conhecimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String nome;

    protected Conhecimento() {}

    public Conhecimento(Long id, String nome) {
        this.id = id;
        this.nome = nome;
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
}
```

**2.2 — `Pessoa.java`**
```java
@Entity
@Table(name = "pessoa")
public class Pessoa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    private String nomeCompleto;

    @Column(nullable = false)
    private LocalDate dataNascimento;

    @Column(nullable = false, unique = true)
    private String email;

    @Column
    private String telefone;

    @Column(nullable = false)
    private String senha;

    // FetchType.EAGER evita problemas de lazy proxy em contexto reactive e native
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "pessoa_conhecimento",
        joinColumns = @JoinColumn(name = "pessoa_id"),
        inverseJoinColumns = @JoinColumn(name = "conhecimento_id"))
    private Set<Conhecimento> conhecimentos = new HashSet<>();

    protected Pessoa() {}

    // Getters
    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getNomeCompleto() { return nomeCompleto; }
    public LocalDate getDataNascimento() { return dataNascimento; }
    public String getEmail() { return email; }
    public String getTelefone() { return telefone; }
    public String getSenha() { return senha; }
    public Set<Conhecimento> getConhecimentos() { return conhecimentos; }

    // Setters (apenas campos mutáveis via service)
    public void setUsername(String username) { this.username = username; }
    public void setNomeCompleto(String nomeCompleto) { this.nomeCompleto = nomeCompleto; }
    public void setDataNascimento(LocalDate dataNascimento) { this.dataNascimento = dataNascimento; }
    public void setEmail(String email) { this.email = email; }
    public void setTelefone(String telefone) { this.telefone = telefone; }
    public void setSenha(String senha) { this.senha = senha; }
    public void setConhecimentos(Set<Conhecimento> conhecimentos) { this.conhecimentos = conhecimentos; }
}
```

---

### Fase 3 — Modelos R2DBC

R2DBC não tem suporte a ManyToMany — gerenciamento manual via tabela de junção.
Sem `.copy()` do Kotlin: para "atualizar" o modelo, instancia-se um novo objeto explicitamente
usando o construtor all-args, reutilizando os campos que não mudam.

**3.1 — `ConhecimentoModel.java`**
```java
@Table("conhecimento")
public class ConhecimentoModel {

    @Id
    private Long id;
    private String nome;

    public ConhecimentoModel() {}

    public ConhecimentoModel(Long id, String nome) {
        this.id = id;
        this.nome = nome;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
}
```

**3.2 — `PessoaModel.java`**

Construtor all-args necessário para criar instância "atualizada" no service R2DBC.
O `id` começa `null` antes do save e é preenchido pelo framework após persistir.

```java
@Table("pessoa")
public class PessoaModel {

    @Id
    private Long id;
    private String username;
    private String nomeCompleto;
    private LocalDate dataNascimento;
    private String email;
    private String telefone;
    private String senha;

    public PessoaModel() {}

    public PessoaModel(Long id, String username, String nomeCompleto,
                       LocalDate dataNascimento, String email,
                       String telefone, String senha) {
        this.id = id;
        this.username = username;
        this.nomeCompleto = nomeCompleto;
        this.dataNascimento = dataNascimento;
        this.email = email;
        this.telefone = telefone;
        this.senha = senha;
    }

    // Getters e setters para todos os campos
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    // ... demais getters/setters
}
```

Equivalência `.copy()` do Kotlin — instanciação explícita no service:
```java
// Kotlin: val atualizada = pessoa.copy(nomeCompleto = dto.nomeCompleto.trim(), ...)
// Java: novo objeto mantendo id, username e senha inalterados
PessoaModel atualizada = new PessoaModel(
    pessoa.getId(),
    pessoa.getUsername(),
    dto.nomeCompleto().trim(),
    dto.dataNascimento(),
    dto.email().trim(),
    dto.telefone() != null ? dto.telefone().trim() : null,
    pessoa.getSenha()
);
```

**3.3 — `PessoaConhecimentoModel.java`**
```java
@Table("pessoa_conhecimento")
public class PessoaConhecimentoModel {

    @Id
    private Long id;       // PK sintética — Spring Data R2DBC exige @Id único
    private Long pessoaId;
    private Long conhecimentoId;

    public PessoaConhecimentoModel() {}

    // Construtor para novos registros (sem id — gerado pelo banco)
    public PessoaConhecimentoModel(Long pessoaId, Long conhecimentoId) {
        this.pessoaId = pessoaId;
        this.conhecimentoId = conhecimentoId;
    }

    // Construtor completo (com id — para leitura do banco)
    public PessoaConhecimentoModel(Long id, Long pessoaId, Long conhecimentoId) {
        this.id = id;
        this.pessoaId = pessoaId;
        this.conhecimentoId = conhecimentoId;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPessoaId() { return pessoaId; }
    public void setPessoaId(Long pessoaId) { this.pessoaId = pessoaId; }
    public Long getConhecimentoId() { return conhecimentoId; }
    public void setConhecimentoId(Long conhecimentoId) { this.conhecimentoId = conhecimentoId; }
}
```

---

### Fase 4 — DTOs (Java Records)

Java Records são imutáveis e sem boilerplate. Bean Validation funciona nos componentes.
Acesso aos campos: `dto.username()` (não `dto.getUsername()`).

**4.1 — `ConhecimentoResponseDTO.java`**
```java
public record ConhecimentoResponseDTO(Long id, String nome) {}
```

**4.2 — `PessoaRequestDTO.java`**
```java
public record PessoaRequestDTO(
    @NotBlank String username,
    @NotBlank String nomeCompleto,
    @NotNull @PastOrPresent LocalDate dataNascimento,
    @NotBlank @Email String email,
    String telefone,
    @NotBlank String senha,
    @NotEmpty List<Long> conhecimentoIds
) {}
```

**4.3 — `PessoaUpdateDTO.java`** (sem username — imutável; sem senha)
```java
public record PessoaUpdateDTO(
    @NotBlank String nomeCompleto,
    @NotNull @PastOrPresent LocalDate dataNascimento,
    @NotBlank @Email String email,
    String telefone,
    @NotEmpty List<Long> conhecimentoIds
) {}
```

**4.4 — `PessoaResponseDTO.java`** (sem senha)
```java
public record PessoaResponseDTO(
    Long id,
    String username,
    String nomeCompleto,
    LocalDate dataNascimento,
    String email,
    String telefone,
    List<ConhecimentoResponseDTO> conhecimentos
) {}
```

---

### Fase 5 — Repositórios

**5.1 — `ConhecimentoRepository.java`**
```java
public interface ConhecimentoRepository extends JpaRepository<Conhecimento, Long> {}
```

**5.2 — `PessoaRepository.java`**
```java
public interface PessoaRepository extends JpaRepository<Pessoa, Long> {
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    boolean existsByEmailAndIdNot(String email, Long id);
}
```

**5.3 — `ConhecimentoR2dbcRepository.java`**
```java
public interface ConhecimentoR2dbcRepository extends R2dbcRepository<ConhecimentoModel, Long> {}
```

**5.4 — `PessoaR2dbcRepository.java`**
```java
public interface PessoaR2dbcRepository extends R2dbcRepository<PessoaModel, Long> {
    Mono<Boolean> existsByUsername(String username);
    Mono<Boolean> existsByEmail(String email);
    Mono<Boolean> existsByEmailAndIdNot(String email, Long id);
}
```

**5.5 — `PessoaConhecimentoR2dbcRepository.java`**
```java
public interface PessoaConhecimentoR2dbcRepository
        extends R2dbcRepository<PessoaConhecimentoModel, Long> {
    Flux<PessoaConhecimentoModel> findByPessoaId(Long pessoaId);
    Mono<Void> deleteByPessoaId(Long pessoaId);
}
```

---

### Fase 6 — Exceções e Handler Global

**6.1 — Exceções customizadas**
```java
public class RecursoNaoEncontradoException extends RuntimeException {
    public RecursoNaoEncontradoException(String message) { super(message); }
}
// idem para RegraNegocioException e ConflitoException
```

**6.2 — `GlobalExceptionHandler.java`** com `ProblemDetail` (RFC 7807)

```java
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ConstraintViolationException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleConstraintViolation(
            ConstraintViolationException ex) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY,
            ex.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining("; ")));
        detail.setTitle("Erro de validação");
        detail.setProperty("timestamp", Instant.now());
        return Mono.just(ResponseEntity.unprocessableEntity().body(detail));
    }

    // RecursoNaoEncontradoException → 404  (title = "Recurso não encontrado")
    // RegraNegocioException → 422
    // ConflitoException → 409
    // Exception genérica → 500
}
```

---

### Fase 7 — Serviços JPA

**7.1 — `ConhecimentoService.java`** (interface)
```java
public interface ConhecimentoService {
    Flux<ConhecimentoResponseDTO> listarTodos();
}
```

**7.2 — `PessoaService.java`** (interface)
```java
public interface PessoaService {
    Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto);
    Flux<PessoaResponseDTO> listarTodos();
    Mono<PessoaResponseDTO> buscarPorId(Long id);
    Mono<PessoaResponseDTO> atualizar(Long id, @Valid PessoaUpdateDTO dto);
    Mono<Void> deletar(Long id);
}
```

**7.3 — `ConhecimentoServiceJpaImpl.java`**
```java
@Service
@Profile("!r2dbc")
public class ConhecimentoServiceJpaImpl implements ConhecimentoService {

    private final ConhecimentoRepository repo;

    public ConhecimentoServiceJpaImpl(ConhecimentoRepository repo) {
        this.repo = repo;
    }

    @Override
    public Flux<ConhecimentoResponseDTO> listarTodos() {
        return Mono.fromCallable(() -> repo.findAll())
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany(Flux::fromIterable)
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()));
    }
}
```

**7.4 — `PessoaServiceJpaImpl.java`**

Padrão principal: operações JPA bloqueantes encapsuladas em `Mono.fromCallable(() -> ...)`
com `subscribeOn(Schedulers.boundedElastic())`.

- `@Service @Profile("!r2dbc") @Validated`
- `TransactionTemplate` construído via `PlatformTransactionManager`
- `criar` e `atualizar` usam `transactionTemplate.execute(status -> { ... })`
- Extension function `Pessoa.toResponseDTO()` do Kotlin → método privado `toResponseDTO(Pessoa)`

```java
@Service
@Profile("!r2dbc")
@Validated
public class PessoaServiceJpaImpl implements PessoaService {

    private final PessoaRepository pessoaRepository;
    private final ConhecimentoRepository conhecimentoRepository;
    private final TransactionTemplate transactionTemplate;

    public PessoaServiceJpaImpl(PessoaRepository pessoaRepository,
                                ConhecimentoRepository conhecimentoRepository,
                                PlatformTransactionManager transactionManager) {
        this.pessoaRepository = pessoaRepository;
        this.conhecimentoRepository = conhecimentoRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto) {
        return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            if (pessoaRepository.existsByUsername(dto.username().trim()))
                throw new ConflitoException("username '" + dto.username() + "' já está em uso");
            if (pessoaRepository.existsByEmail(dto.email().trim()))
                throw new ConflitoException("email '" + dto.email() + "' já está em uso");
            var conhecimentos = buscarConhecimentos(dto.conhecimentoIds());
            var pessoa = new Pessoa();
            pessoa.setUsername(dto.username().trim());
            pessoa.setNomeCompleto(dto.nomeCompleto().trim());
            pessoa.setDataNascimento(dto.dataNascimento());
            pessoa.setEmail(dto.email().trim());
            pessoa.setTelefone(dto.telefone() != null ? dto.telefone().trim() : null);
            pessoa.setSenha(dto.senha());
            pessoa.setConhecimentos(new HashSet<>(conhecimentos));
            return toResponseDTO(pessoaRepository.save(pessoa));
        })).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Flux<PessoaResponseDTO> listarTodos() {
        return Mono.fromCallable(() -> pessoaRepository.findAll())
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany(Flux::fromIterable)
            .map(this::toResponseDTO);
    }

    @Override
    public Mono<PessoaResponseDTO> buscarPorId(Long id) {
        return Mono.fromCallable(() ->
            pessoaRepository.findById(id)
                .map(this::toResponseDTO)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id))
        ).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<PessoaResponseDTO> atualizar(Long id, @Valid PessoaUpdateDTO dto) {
        return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            var pessoa = pessoaRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id));
            if (pessoaRepository.existsByEmailAndIdNot(dto.email().trim(), id))
                throw new ConflitoException("email '" + dto.email() + "' já está em uso");
            var conhecimentos = buscarConhecimentos(dto.conhecimentoIds());
            pessoa.setNomeCompleto(dto.nomeCompleto().trim());
            pessoa.setDataNascimento(dto.dataNascimento());
            pessoa.setEmail(dto.email().trim());
            pessoa.setTelefone(dto.telefone() != null ? dto.telefone().trim() : null);
            pessoa.setConhecimentos(new HashSet<>(conhecimentos));
            return toResponseDTO(pessoaRepository.save(pessoa));
        })).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<Void> deletar(Long id) {
        return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            pessoaRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id));
            pessoaRepository.deleteById(id);
            return true;
        })).subscribeOn(Schedulers.boundedElastic()).then();
    }

    private List<Conhecimento> buscarConhecimentos(List<Long> ids) {
        return ids.stream()
            .map(id -> conhecimentoRepository.findById(id)
                .orElseThrow(() -> new RegraNegocioException("Conhecimento não encontrado: id=" + id)))
            .toList();
    }

    private PessoaResponseDTO toResponseDTO(Pessoa pessoa) {
        var conhecimentos = pessoa.getConhecimentos().stream()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
            .toList();
        return new PessoaResponseDTO(
            pessoa.getId(), pessoa.getUsername(), pessoa.getNomeCompleto(),
            pessoa.getDataNascimento(), pessoa.getEmail(), pessoa.getTelefone(), conhecimentos);
    }
}
```

---

### Fase 8 — Serviços R2DBC

**8.1 — `ConhecimentoServiceR2dbcImpl.java`** (`@Profile("r2dbc")`)

```java
@Service
@Profile("r2dbc")
public class ConhecimentoServiceR2dbcImpl implements ConhecimentoService {

    private final ConhecimentoR2dbcRepository repo;

    public ConhecimentoServiceR2dbcImpl(ConhecimentoR2dbcRepository repo) {
        this.repo = repo;
    }

    @Override
    public Flux<ConhecimentoResponseDTO> listarTodos() {
        return repo.findAll()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()));
    }
}
```

**8.2 — `PessoaServiceR2dbcImpl.java`** (`@Profile("r2dbc")`)

Usa `TransactionalOperator` (reativo) em vez de `TransactionTemplate` (bloqueante).
"Copy" do Kotlin substituído por `new PessoaModel(...)` com campos explícitos.

```java
@Service
@Profile("r2dbc")
@Validated
public class PessoaServiceR2dbcImpl implements PessoaService {

    private final PessoaR2dbcRepository pessoaRepository;
    private final ConhecimentoR2dbcRepository conhecimentoRepository;
    private final PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository;
    private final TransactionalOperator transactionalOperator;

    // construtor com todos os campos

    @Override
    public Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto) {
        var operation = pessoaRepository.existsByUsername(dto.username().trim())
            .flatMap(exists -> {
                if (exists) return Mono.error(new ConflitoException("username '" + dto.username() + "' já está em uso"));
                return pessoaRepository.existsByEmail(dto.email().trim());
            })
            .flatMap(exists -> {
                if (exists) return Mono.error(new ConflitoException("email '" + dto.email() + "' já está em uso"));
                return validarConhecimentos(dto.conhecimentoIds());
            })
            .flatMap(conhecimentos -> {
                var pessoa = new PessoaModel(null, dto.username().trim(),
                    dto.nomeCompleto().trim(), dto.dataNascimento(),
                    dto.email().trim(),
                    dto.telefone() != null ? dto.telefone().trim() : null,
                    dto.senha());
                return pessoaRepository.save(pessoa)
                    .flatMap(saved -> salvarVinculos(saved.getId(), conhecimentos)
                        .then(Mono.just(toResponseDTO(saved, conhecimentos))));
            });
        return transactionalOperator.transactional(operation);
    }

    @Override
    public Mono<PessoaResponseDTO> atualizar(Long id, @Valid PessoaUpdateDTO dto) {
        var operation = pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id)))
            .flatMap(pessoa ->
                pessoaRepository.existsByEmailAndIdNot(dto.email().trim(), id)
                    .flatMap(emailConflito -> {
                        if (emailConflito) return Mono.error(new ConflitoException("email '" + dto.email() + "' já está em uso"));
                        return validarConhecimentos(dto.conhecimentoIds());
                    })
                    .flatMap(conhecimentos -> {
                        // "copy" do Kotlin: novo objeto com id, username e senha preservados
                        var atualizada = new PessoaModel(
                            pessoa.getId(), pessoa.getUsername(),
                            dto.nomeCompleto().trim(), dto.dataNascimento(),
                            dto.email().trim(),
                            dto.telefone() != null ? dto.telefone().trim() : null,
                            pessoa.getSenha());
                        return pessoaConhecimentoRepository.deleteByPessoaId(id)
                            .then(salvarVinculos(id, conhecimentos))
                            .then(pessoaRepository.save(atualizada))
                            .map(saved -> toResponseDTO(saved, conhecimentos));
                    })
            );
        return transactionalOperator.transactional(operation);
    }

    // listarTodos, buscarPorId, deletar — mesma lógica do Kotlin

    private Mono<List<ConhecimentoModel>> validarConhecimentos(List<Long> ids) {
        return Flux.fromIterable(ids)
            .flatMap(id -> conhecimentoRepository.findById(id)
                .switchIfEmpty(Mono.error(new RegraNegocioException("Conhecimento não encontrado: id=" + id))))
            .collectList();
    }

    private Mono<List<ConhecimentoModel>> carregarConhecimentos(Long pessoaId) {
        return pessoaConhecimentoRepository.findByPessoaId(pessoaId)
            .flatMap(pc -> conhecimentoRepository.findById(pc.getConhecimentoId()))
            .collectList();
    }

    private Mono<Void> salvarVinculos(Long pessoaId, List<ConhecimentoModel> conhecimentos) {
        return Flux.fromIterable(conhecimentos)
            .flatMap(c -> pessoaConhecimentoRepository.save(
                new PessoaConhecimentoModel(pessoaId, c.getId())))
            .then();
    }

    private PessoaResponseDTO toResponseDTO(PessoaModel pessoa, List<ConhecimentoModel> conhecimentos) {
        var dtos = conhecimentos.stream()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
            .toList();
        return new PessoaResponseDTO(pessoa.getId(), pessoa.getUsername(),
            pessoa.getNomeCompleto(), pessoa.getDataNascimento(),
            pessoa.getEmail(), pessoa.getTelefone(), dtos);
    }
}
```

---

### Fase 9 — Controllers

Conteúdo idêntico ao Kotlin em lógica; apenas sintaxe Java.

**9.1 — `ConhecimentoController.java`**
```java
@RestController
@RequestMapping("/conhecimentos")
public class ConhecimentoController {

    private final ConhecimentoService service;

    public ConhecimentoController(ConhecimentoService service) {
        this.service = service;
    }

    @GetMapping
    public Flux<ConhecimentoResponseDTO> listarTodos() {
        return service.listarTodos();
    }
}
```

**9.2 — `PessoaController.java`**
```java
@RestController
@RequestMapping("/pessoas")
public class PessoaController {

    private final PessoaService service;

    public PessoaController(PessoaService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<PessoaResponseDTO> criar(@RequestBody PessoaRequestDTO dto) {
        return service.criar(dto);
    }

    @GetMapping
    public Flux<PessoaResponseDTO> listarTodos() { return service.listarTodos(); }

    @GetMapping("/{id}")
    public Mono<PessoaResponseDTO> buscarPorId(@PathVariable Long id) {
        return service.buscarPorId(id);
    }

    @PutMapping("/{id}")
    public Mono<PessoaResponseDTO> atualizar(@PathVariable Long id,
                                              @RequestBody PessoaUpdateDTO dto) {
        return service.atualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> deletar(@PathVariable Long id) {
        return service.deletar(id);
    }
}
```

---

### Fase 10 — Configurações

**10.1 — `SecurityConfig.java`**
```java
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {
    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .authorizeExchange(ex -> ex.anyExchange().permitAll())
            .build();
    }
}
```

**10.2 — `R2dbcConfig.java`** (`@Profile("r2dbc")`)

Idêntico ao Kotlin: `TransactionalOperator` + `R2dbcMappingContext(forceQuote=false)`.

```java
@Configuration
@Profile("r2dbc")
@EnableR2dbcRepositories
public class R2dbcConfig {

    @Bean
    public TransactionalOperator transactionalOperator(ReactiveTransactionManager tm) {
        return TransactionalOperator.create(tm);
    }

    @Bean
    public R2dbcMappingContext r2dbcMappingContext() {
        var context = new R2dbcMappingContext();
        context.setForceQuote(false);   // evita "bad SQL grammar" com r2dbc-h2
        return context;
    }
}
```

**10.3 — `NativeHints.java`**

Tradução 1:1 do Kotlin — a API é Java-based. Única diferença: classe anônima no lugar de `object :`.

```java
// Kotlin: object : ClassPathScanningCandidateComponentProvider(false) {
//     override fun isCandidateComponent(b: AnnotatedBeanDefinition): Boolean = true
// }
// Java:
new ClassPathScanningCandidateComponentProvider(false) {
    @Override
    protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
        return true;
    }
};
```

Os 6 padrões de reflexão são idênticos (ver ADR do projeto Kotlin):
1. JBoss Logging `*_$logger` — escanear `org.hibernate` por sufixo
2. `StrategySelectorImpl` — registrar implementações das interfaces de estratégia
3. `OrmAnnotationDescriptor` — registrar `org.hibernate.boot.models.annotations.internal`
4. `DialectOverride.getDeclaredClasses()` — `MemberCategory.DECLARED_CLASSES`
5. Array types dos event listeners — `"[L" + className + ";"` registration
6. Array types dos DTOs/entidades/modelos — para SpringDoc + Jackson `ArrayType.construct`

```java
@Configuration
@ImportRuntimeHints(NativeHints.class)
public class NativeHintsConfig {}

public class NativeHints implements RuntimeHintsRegistrar {
    private static final List<String> STRATEGY_INTERFACES = List.of(
        "org.hibernate.boot.model.relational.ColumnOrderingStrategy",
        "org.hibernate.boot.model.naming.PhysicalNamingStrategy",
        "org.hibernate.boot.model.naming.ImplicitNamingStrategy",
        "org.hibernate.id.IdentifierGenerator",
        "org.hibernate.context.spi.CurrentSessionContext",
        "org.hibernate.engine.transaction.jta.platform.spi.JtaPlatform"
    );

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        ClassLoader cl = classLoader != null ? classLoader : ClassLoader.getSystemClassLoader();
        // ... mesma lógica do Kotlin traduzida para Java
    }
}
```

---

### Fase 11 — Testes Unitários (Mockito)

**11.1 — `PessoaServiceTest.java`**

Substitui `io.mockk:mockk` por `org.mockito:mockito-core` (já incluso via `spring-boot-test`).

```java
@ExtendWith(MockitoExtension.class)
class PessoaServiceTest {

    @Mock PessoaRepository pessoaRepository;
    @Mock ConhecimentoRepository conhecimentoRepository;
    @Mock PlatformTransactionManager transactionManager;

    PessoaService service;

    @BeforeEach
    void setup() {
        // TransactionTemplate.execute() chama getTransaction() — precisa de retorno não-nulo
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
            .thenReturn(mock(TransactionStatus.class));
        service = new PessoaServiceJpaImpl(pessoaRepository, conhecimentoRepository, transactionManager);
    }

    private PessoaRequestDTO requestDTO() {
        return new PessoaRequestDTO("joao", "João Silva",
            LocalDate.of(1990, 1, 1), "joao@example.com", null, "secret", List.of(1L));
    }

    private PessoaUpdateDTO updateDTO() {
        return new PessoaUpdateDTO("João Atualizado",
            LocalDate.of(1990, 1, 1), "joao@example.com", null, List.of(1L));
    }
    // ...
}
```

Equivalências mockk → Mockito:

| Mockk | Mockito |
|---|---|
| `every { repo.existsByUsername("joao") } returns true` | `when(repo.existsByUsername("joao")).thenReturn(true)` |
| `every { repo.findById(99L) } returns Optional.empty()` | `when(repo.findById(99L)).thenReturn(Optional.empty())` |
| `every { repo.save(any()) } returns pessoaSalva` | `when(repo.save(any())).thenReturn(pessoaSalva)` |
| `mockk(relaxed = true)` | `@Mock` padrão (retorna null/false/0) + stub explícito do que precisa |

Os mesmos 9 cenários de teste do projeto Kotlin, usando `StepVerifier`:
1. `criar` → `ConflitoException` quando username duplicado
2. `criar` → `ConflitoException` quando email duplicado
3. `criar` → `RegraNegocioException` quando conhecimento não existe
4. `criar` → salva com sucesso, DTO com campos corretos
5. `buscarPorId` → `RecursoNaoEncontradoException` quando não existe
6. `atualizar` → `RecursoNaoEncontradoException` quando não existe
7. `atualizar` → `ConflitoException` quando email em uso por outra pessoa
8. `deletar` → `RecursoNaoEncontradoException` quando não existe
9. `PessoaRequestDTO` rejeita `dataNascimento` futura (via `Validation.buildDefaultValidatorFactory()`)

---

### Fase 12 — Testes de Integração HTTP

**12.1 — `AbstractPessoaControllerTest.java`**

Conteúdo quase idêntico ao Kotlin. Principais diferenças de sintaxe:
```java
// Kotlin: private val suffix = UUID.randomUUID().toString().take(8)
private final String suffix = UUID.randomUUID().toString().substring(0, 8);

// Kotlin: (body["id"] as Number).toLong()
((Number) body.get("id")).longValue()

// Kotlin: mapOf("key" to "value")
Map.of("key", "value")

// Kotlin: mapOf(...) + overrides
// Java: usar Map.copyOf + HashMap para merge, ou construir o Map com todos os campos
```

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient  // pacote Boot 4.x: org.springframework.boot.webtestclient.autoconfigure
abstract class AbstractPessoaControllerTest {

    @Autowired
    WebTestClient client;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    // 11 testes idênticos ao Kotlin em lógica
}
```

**12.2 — `PessoaControllerJpaTest.java`** (sem anotação extra — perfil padrão)
```java
class PessoaControllerJpaTest extends AbstractPessoaControllerTest {}
```

**12.3 — `PessoaControllerR2dbcTest.java`**
```java
@ActiveProfiles("r2dbc")
class PessoaControllerR2dbcTest extends AbstractPessoaControllerTest {}
```

---

## Comandos Maven

```bash
# Executar em modo JVM (perfil padrão JPA)
./mvnw spring-boot:run

# Executar com H2 Console
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# Executar com perfil R2DBC
./mvnw spring-boot:run -Dspring-boot.run.profiles=r2dbc

# Rodar testes
./mvnw test

# Compilar imagem nativa local (requer GraalVM JDK 25 instalado)
./mvnw -Pnative native:compile

# Criar imagem Docker nativa (equivalente ao bootBuildImage do Gradle)
./mvnw -Pnative spring-boot:build-image
```

---

## Ordem de Implementação

```
Fase 0 (pom.xml) ✅
→ Fase 1 (resources) ✅
→ Fase 2 (entidades JPA) ✅
→ Fase 3 (modelos R2DBC) ✅
→ Fase 4 (DTOs — records) ✅
→ Fase 5 (repositórios) ✅
→ Fase 6 (exceções + handler) ✅
→ Fase 7 (serviço JPA) ✅
→ Fase 9 (controllers) ✅
→ Fase 10.1 (SecurityConfig) ✅
→ Fase 8 (serviço R2DBC) ✅
→ Fase 10.2-10.3 (R2dbcConfig + NativeHints) ✅
→ Fase 11 (testes unitários) ✅
→ Fase 12 (testes de integração) ✅
→ ./mvnw test — 32 testes, 0 falhas ✅
→ Fase 13 (compilação nativa GraalVM) ⬜
```

Verificação JVM: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` +
testes manuais via Swagger UI em `http://localhost:8080/swagger-ui.html`. ✅ (pronto para execução)

---

## Próximo Passo — Fase 13: Compilação Nativa GraalVM

Todas as fases de código e testes estão concluídas (`./mvnw test`: 32 testes, 0 falhas).
O próximo passo é validar a compilação nativa.

### Pré-requisito
GraalVM JDK 25 instalado e `JAVA_HOME` apontando para ele:
```bash
java -version   # deve exibir GraalVM 25
```

### Opção A — Nativo local
```bash
./mvnw -Pnative native:compile
# Binário gerado em: target/dados-pessoais
```

### Opção B — Imagem Docker nativa (sem GraalVM local)
```bash
./mvnw -Pnative spring-boot:build-image
# Usa builder ghcr.io/graalvm/native-image-community:25 via Buildpacks
```

### O que verificar após o build nativo
1. Binário inicia em < 100 ms
2. `GET /conhecimentos` retorna os 5 registros seed
3. CRUD de `Pessoa` funciona via Swagger UI (`/swagger-ui.html`)
4. Perfil R2DBC: `./target/dados-pessoais --spring.profiles.active=r2dbc`

### Possíveis ajustes em `NativeHints.java`
Se o build nativo falhar com `ClassNotFoundException` ou `NoSuchMethodException`
em tempo de execução, adicionar o tipo faltante no método `registerHints` seguindo
os 6 padrões já implementados (ver seção "Observações sobre GraalVM Native" abaixo).

---

## Observações sobre GraalVM Native (Maven)

O `native-maven-plugin` é ativado pelo profile `native` que o `spring-boot-starter-parent`
configura automaticamente. Para builds nativos:

```bash
# Nativo local (GraalVM instalado)
./mvnw -Pnative native:compile

# Docker nativo — builder muslib (estático) + runtime distroless
# Usar Dockerfile.native idêntico ao do projeto Kotlin:
# Builder: ghcr.io/graalvm/native-image-community:25-muslib
# NATIVE_IMAGE_OPTIONS='--static --libc=musl'
# Runtime: gcr.io/distroless/static-debian12
./mvnw -Pnative spring-boot:build-image
```

Os 6 padrões de reflexão do `NativeHints.java` e todos os workarounds documentados
no ADR do projeto Kotlin (`spring-webmvc` runtime, `bytecode.provider=none`,
auto-config excludes com nomes Boot 4.x) são mantidos sem alteração.
