# ADR — Decisões e Problemas na Compilação Nativa (GraalVM)

Registro técnico dos problemas encontrados e soluções aplicadas ao compilar e executar
o projeto como imagem nativa GraalVM. Organizado cronologicamente.

Informações gerais em https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-with-GraalVM

---

## 1. Java toolchain 24 não encontrado

**Contexto:** Gradle 9 + `java.toolchain.languageVersion = 24`.

**Problema:** A máquina de desenvolvimento tem JDK 25, não 24. O Gradle falhou ao
tentar provisionar o JDK 24:

```
Could not resolve io.github.gradle-jdk.adoptium:24:...
```

**Solução:** Alterar o toolchain para JDK 25 em `build.gradle.kts`:

```kotlin
java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}
```

---

## 2. Inconsistência de target JVM entre Kotlin e Java

**Contexto:** JDK 25 no toolchain, mas Kotlin 2.2.21 não suporta `JVM_25`.

**Problema:** Kotlin compilava com `JVM_24` (fallback automático) enquanto `compileJava`
ainda apontava para 25, gerando aviso de inconsistência e possíveis falhas de build.

**Solução:** Fixar ambos explicitamente em `build.gradle.kts`:

```kotlin
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_24
    }
}
tasks.withType<JavaCompile>().configureEach {
    options.release = 24
}
```

---

## 3. `libz.so.1` ausente na imagem de runtime

**Contexto:** Build nativo dinâmico (glibc) com `distroless/base-debian12` como runtime.

**Problema:** O binário nativo dependia de `libz.so.1` (zlib), que não está presente
na imagem base:

```
/app/dados-pessoais: error while loading shared libraries: libz.so.1: cannot open shared object file
```

**Tentativa fracassada:** Trocar para `distroless/cc-debian12` — ainda sem zlib.

**Solução:** Usar compilação **estática com musl libc**, eliminando todas as dependências
dinâmicas:

- Builder: `ghcr.io/graalvm/native-image-community:25-muslib`
- Flags: `NATIVE_IMAGE_OPTIONS='--static --libc=musl'`
- Runtime: `gcr.io/distroless/static-debian12` (sem nenhuma lib dinâmica necessária)

---

## 4. SIGSEGV no compilador `native-image` ao processar `WebMvcSecurityConfiguration`

**Contexto:** Spring Security registra `WebMvcSecurityConfiguration$CompositeFilterChainProxy`
para reflection hints mesmo em aplicações WebFlux.

**Problema:** `WebMvcSecurityConfiguration` implementa `WebMvcConfigurer`, que pertence
ao módulo `spring-webmvc` — ausente no classpath de uma aplicação WebFlux. O GraalVM CE
25.0.2 crasha com SIGSEGV (em vez de tratar graciosamente o `NoClassDefFoundError`) ao
tentar processar essa classe durante a análise estática:

```
Warning: Could not register complete reflection metadata for
  WebMvcSecurityConfiguration$CompositeFilterChainProxy.
  Reason: NoClassDefFoundError: WebMvcConfigurer
# SIGSEGV at SystemDictionary::resolve_or_fail
```

**Causa raiz:** Bug no GraalVM CE 25.0.2 — o tratamento de `NoClassDefFoundError`
em análise multi-thread causa SIGSEGV. O bug deveria estar no Spring Security (não
registrar hints MVC quando `spring-webmvc` não está no classpath).

**Solução (workaround):**

1. Adicionar `spring-webmvc` como `runtimeOnly` para tornar `WebMvcConfigurer` disponível
   durante a análise do `native-image`:

```kotlin
// build.gradle.kts
runtimeOnly("org.springframework:spring-webmvc")
```

2. Garantir que o tipo de aplicação permanece reativo, mesmo com `spring-webmvc` no classpath:

```properties
# application.properties
spring.main.web-application-type=reactive
```

> `runtimeOnly` significa que a dependência está no classpath em runtime mas não é usada
> pela lógica da aplicação. A análise de mundo fechado do GraalVM exclui código não alcançável,
> então as classes MVC não entram no binário final.

---

## 5. ByteBuddy incompatível com native image

**Problema:** Hibernate usa ByteBuddy para geração de bytecode em runtime (lazy-loading
proxies), o que é incompatível com a imagem nativa GraalVM.

**Solução:**

```properties
# application.properties
spring.jpa.properties.hibernate.bytecode.provider=none
```

---

## 6. `NativeHints` — cinco padrões de reflexão não cobertos pelo Spring Boot AOT

O Spring Boot AOT gera hints de reflexão automaticamente para a maioria dos casos, mas
há cinco padrões no Hibernate 7.x que escapam dessa cobertura. Todos foram resolvidos
com uma classe `RuntimeHintsRegistrar` customizada em
`src/main/kotlin/br/webmobi/dadospessoais/config/NativeHints.kt`.

### Padrão 1 — JBoss Logging `*_$logger` classes

**Causa:** `JpaLogger.<clinit>` chama `Class.forName("...JpaLogger_$logger")` para carregar
a implementação gerada pelo processador de anotação do JBoss Logging para `@MessageLogger`.
Em native image, a classe está ausente do classpath se não for registrada.

**Sintoma:**
```
java.lang.IllegalArgumentException: entityManagerFactory: null
  at org.hibernate.jpa.internal.JpaLogger_$logger.<clinit>
```

**Solução:** Escanear `org.hibernate` em tempo de AOT e registrar todas as classes com
sufixo `_$logger`:

```kotlin
scanByNameFilter(hints, cl, "org.hibernate") { it.endsWith("_\$logger") }
```

---

### Padrão 2 — `StrategySelectorImpl` instancia implementações de estratégia

**Causa:** `StrategySelectorImpl.create()` chama `getDeclaredConstructor().newInstance()`
para instanciar estratégias do Hibernate (naming strategies, `ColumnOrderingStrategy`, etc.).
Os construtores precisam de `INVOKE_DECLARED_CONSTRUCTORS` registrado.

**Sintoma:**
```
NoSuchMethodException: ColumnOrderingStrategyStandard.<init>()
  at StrategySelectorImpl.create
```

**Solução:** Para cada interface de estratégia, escanear e registrar implementações concretas:

```kotlin
// Interfaces: ColumnOrderingStrategy, PhysicalNamingStrategy, ImplicitNamingStrategy,
//             IdentifierGenerator, CurrentSessionContext, JtaPlatform
scanner.addIncludeFilter(AssignableTypeFilter(iface))
scanner.findCandidateComponents("org.hibernate")
    .forEach { registerClass(hints, it.beanClassName!!, cl) }
```

---

### Padrão 3 — `OrmAnnotationDescriptor.createUsage` instancia proxies de anotação

**Causa:** `OrmAnnotationDescriptor.createUsage()` chama
`getDeclaredConstructor(ModelsContext.class).newInstance()` para criar proxies de cada
anotação JPA/Hibernate em tempo de inicialização. As classes em
`org.hibernate.boot.models.annotations.internal` (ex.: `CacheAnnotation`) precisam ter
seus construtores declarados registrados.

**Sintoma:**
```
NoSuchMethodException: CacheAnnotation.<init>(ModelsContext)
  at OrmAnnotationDescriptor$DynamicCreator.resolveConstructor
```

**Solução:** Registrar todas as classes do pacote de implementação dos descritores:

```kotlin
scanByNameFilter(hints, cl, "org.hibernate.boot.models.annotations.internal") { true }
```

---

### Padrão 4 — `DialectOverridesAnnotationHelper` precisa de `getDeclaredClasses()`

**Causa:** `DialectOverridesAnnotationHelper.<clinit>` chama
`DialectOverride.class.getDeclaredClasses()` para construir o mapa
`@SQLInsert → @DialectOverride.SQLInsert` etc. Em native image, `getDeclaredClasses()`
retorna array vazio se `MemberCategory.DECLARED_CLASSES` não estiver registrado —
tornando o mapa vazio e causando falha em qualquer entidade.

**Sintoma:**
```
HibernateException: Specified Annotation type (SQLInsert) does not have an override form
  at DialectOverridesAnnotationHelper.getOverrideAnnotation
```

**Solução:**

```kotlin
val dialectOverride = Class.forName("org.hibernate.annotations.DialectOverride", false, cl)
hints.reflection().registerType(dialectOverride, MemberCategory.DECLARED_CLASSES)
dialectOverride.declaredClasses.forEach { inner ->
    registerClass(hints, inner.name, cl)
}
```

---

### Padrão 5 — `EventListenerGroupImpl` precisa de tipos array registrados

**Causa:** `EventListenerGroupImpl.internalAppend()` chama
`Array.newInstance(listenerType, size)` para todos os tipos de event listener do Hibernate.
Em native image, registrar `PreFlushEventListener` **não** registra `PreFlushEventListener[]`
— o tipo array precisa de entrada separada em reachability metadata.

**Sintoma:**
```
MissingReflectionRegistrationError: Cannot reflectively instantiate array class
  'org.hibernate.event.spi.PreFlushEventListener[]'
  at EventListenerGroupImpl.internalAppend
```

**Complicação adicional:** `ClassPathScanningCandidateComponentProvider` rejeita interfaces
por padrão em `isCandidateComponent(AnnotatedBeanDefinition)` — aceita apenas classes
concretas. Todos os event listeners do Hibernate são interfaces. Foi necessário criar uma
variante do scanner que sobrescreve esse método:

```kotlin
object : ClassPathScanningCandidateComponentProvider(false) {
    override fun isCandidateComponent(beanDefinition: AnnotatedBeanDefinition): Boolean = true
}
```

**Solução:**

```kotlin
listenerScanner.findCandidateComponents("org.hibernate.event.spi").forEach { bd ->
    registerClass(hints, bd.beanClassName!!, cl)
    hints.reflection().registerType(
        Class.forName("[L${bd.beanClassName!!};", false, cl)   // tipo array
    )
}
```

---

### Padrão 6 — SpringDoc cria arrays de DTOs da aplicação para gerar schema OpenAPI

**Causa:** `WebFluxSupportConverter` do SpringDoc converte `Flux<T>` em `T[]` para resolver
o schema OpenAPI de endpoints reativos. Internamente, Jackson chama
`Array.newInstance(T.class, 0)` em `ArrayType.construct`. Em native image, o tipo array
`PessoaResponseDTO[]` precisa de entrada de reflexão própria, separada de `PessoaResponseDTO`.

**Sintoma:** Erro no worker reativo ao acessar o Swagger UI:

```
MissingReflectionRegistrationError: Cannot reflectively instantiate array class
  'br.webmobi.dadospessoais.dto.PessoaResponseDTO[]'
  at com.fasterxml.jackson.databind.type.ArrayType.construct
  at org.springdoc.core.converters.WebFluxSupportConverter.resolve
```

**Solução:** Escanear os pacotes `dto` e `entity` da aplicação e registrar o tipo array
para cada classe encontrada:

```kotlin
for (pkg in listOf("br.webmobi.dadospessoais.dto", "br.webmobi.dadospessoais.entity")) {
    appScanner.findCandidateComponents(pkg).forEach { bd ->
        registerClass(hints, bd.beanClassName!!, cl)
        hints.reflection().registerType(
            Class.forName("[L${bd.beanClassName!!};", false, cl)
        )
    }
}
```

---

## 7. Perfil R2DBC — implementação alternativa nativa não-bloqueante

### 7.1 Estratégia: interface + perfil Spring

**Contexto:** Os controllers injetam `PessoaService` e `ConhecimentoService` como tipos concretos.
Para trocar a implementação por perfil sem alterar os controllers, as classes foram convertidas
em interfaces e as implementações renomeadas com sufixo `JpaImpl` / `R2dbcImpl`.

**Regra de ativação:**
- Perfil `!r2dbc` (qualquer outro perfil, incluindo o padrão): `PessoaServiceJpaImpl` / `ConhecimentoServiceJpaImpl`
- Perfil `r2dbc`: `PessoaServiceR2dbcImpl` / `ConhecimentoServiceR2dbcImpl`

---

### 7.2 ManyToMany sem suporte nativo no R2DBC

**Problema:** Spring Data R2DBC não suporta `@ManyToMany` nem carregamento associativo automático.
A relação `Pessoa ↔ Conhecimento` via tabela `pessoa_conhecimento` precisa ser gerenciada manualmente.

**Solução:**
- `PessoaConhecimentoModel` mapeia a tabela de junção com uma **PK sintética** (`BIGINT GENERATED BY DEFAULT AS IDENTITY`), necessária porque Spring Data R2DBC exige um único campo `@Id`.
- A unicidade real é garantida pelo constraint `UNIQUE (pessoa_id, conhecimento_id)` no banco.
- `PessoaConhecimentoRepository.deleteByPessoaId` é um derived delete query (Spring Data resolve para `DELETE FROM pessoa_conhecimento WHERE pessoa_id = ?`).
- `carregarConhecimentos(pessoaId)` faz dois selects em sequência (join table → conhecimento); sem join nativo, mas aceitável para volumes de dados pequenos.

---

### 7.3 Schema via `schema.sql` com `IF NOT EXISTS`

**Problema:** R2DBC não tem equivalente ao `spring.jpa.hibernate.ddl-auto`. O schema deve ser
provisionado explicitamente.

**Solução:** `schema.sql` com `IF NOT EXISTS` em todos os `CREATE TABLE`. Isso torna o arquivo
inócuo no perfil JPA (onde o Hibernate já cria as tabelas via `ddl-auto=create` antes que
`spring.sql.init` rode, graças ao `defer-datasource-initialization=true`).

No perfil R2DBC, Spring Boot detecta a ausência de `DataSource` bean e usa o `ConnectionFactory`
R2DBC para executar o script — sem necessidade de configuração adicional além de `spring.sql.init.mode=always`.

---

### 7.4 Exclusão de auto-configurações — reorganização de pacotes no Spring Boot 4.x

**Problema:** Com ambas as dependências JPA e R2DBC no classpath, Spring Boot tentaria configurar
`DataSource`, `EntityManagerFactory` e `JpaRepositories` mesmo no perfil R2DBC (e vice-versa).

A solução óbvia é usar `spring.autoconfigure.exclude`, mas há uma armadilha crítica:

**Spring Boot 4.x moveu todas as classes de auto-configuração para pacotes específicos de módulo.**
Os nomes do Spring Boot 3.x (todos em `org.springframework.boot.autoconfigure.*`) não existem
mais e as exclusões são silenciosamente ignoradas — sem erro, sem aviso, sem efeito.

**Nomes Spring Boot 3.x (não funcionam no 4.x — usados incorretamente na implementação inicial):**
```
org.springframework.boot.autoconfigure.r2dbc.R2dbcAutoConfiguration
org.springframework.boot.autoconfigure.data.r2dbc.R2dbcRepositoriesAutoConfiguration
org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration
org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration
org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration
org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration
org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration
org.springframework.boot.autoconfigure.h2.H2ConsoleAutoConfiguration
```

**Nomes Spring Boot 4.x corretos (confirmados por inspeção dos JARs):**

| Módulo JAR | Classe de auto-configuração |
|---|---|
| `spring-boot-r2dbc` | `org.springframework.boot.r2dbc.autoconfigure.R2dbcAutoConfiguration` |
| `spring-boot-r2dbc` | `org.springframework.boot.r2dbc.autoconfigure.R2dbcInitializationAutoConfiguration` |
| `spring-boot-r2dbc` | `org.springframework.boot.r2dbc.autoconfigure.R2dbcTransactionManagerAutoConfiguration` |
| `spring-boot-data-r2dbc` | `org.springframework.boot.data.r2dbc.autoconfigure.DataR2dbcAutoConfiguration` |
| `spring-boot-data-r2dbc` | `org.springframework.boot.data.r2dbc.autoconfigure.DataR2dbcRepositoriesAutoConfiguration` |
| `spring-boot-data-jpa` | `org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration` |
| `spring-boot-jdbc` | `org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration` |
| `spring-boot-jdbc` | `org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration` |
| `spring-boot-jdbc` | `org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration` |
| `spring-boot-hibernate` | `org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration` |
| `spring-boot-h2console` | `org.springframework.boot.h2console.autoconfigure.H2ConsoleAutoConfiguration` |

**Efeito colateral descoberto:** `DataSourceAutoConfiguration` no Spring Boot 4.x tem
`@ConditionalOnMissingBean(type = "io.r2dbc.spi.ConnectionFactory")`. Isso significa que a mera
presença de `r2dbc-h2` no classpath (que aciona `R2dbcAutoConfiguration` e cria um `ConnectionFactory`)
impede a criação do `DataSource`, o que por sua vez impede `DataJpaRepositoriesAutoConfiguration` de
criar os repositórios JPA. O perfil padrão falha silenciosamente se `R2dbcAutoConfiguration` não for
excluída com o nome correto.

**Solução aplicada:** `application.properties` exclui toda a pilha R2DBC; `application-r2dbc.properties`
exclui toda a pilha JPA/JDBC/Hibernate/H2. Todos os 10 testes passam após a correção.

---

### 7.5 H2 R2DBC — `SELECT "table".* FROM "table"` não é suportado

**Problema:** Spring Data R2DBC com `forceQuote = true` (padrão) gera SQL com identificadores
entre aspas duplas: `SELECT "conhecimento".* FROM "conhecimento"`. O driver r2dbc-h2 rejeita
essa sintaxe com `bad SQL grammar`, pois não suporta qualificador de tabela com aspas antes de `.*`.

**Diagnóstico:**
```
executeMany; bad SQL grammar [SELECT "conhecimento".* FROM "conhecimento"]
```

**Solução:** Bean `R2dbcMappingContext` com `isForceQuote = false` em `R2dbcConfig`:

```kotlin
@Bean
fun r2dbcMappingContext(): R2dbcMappingContext {
    val context = R2dbcMappingContext()
    context.isForceQuote = false
    return context
}
```

Isso gera `SELECT conhecimento.* FROM conhecimento` (sem aspas), aceito pelo driver.
O bean é `@Profile("r2dbc")` via a classe `R2dbcConfig`, sem efeito no perfil JPA.

---

### 7.6 GraalVM native image com R2DBC

**Consideração:** O binário nativo inclui ambas as implementações (JPA e R2DBC). Spring Boot AOT
processa todos os beans independente de `@Profile`, gerando hints para os dois caminhos.
O perfil é selecionado em runtime via variável de ambiente ou argumento `--spring.profiles.active`.

**Ajuste realizado:** O pacote `br.webmobi.dadospessoais.model` foi adicionado ao scan do
Padrão 6 em `NativeHints.kt`, garantindo que os tipos array dos modelos R2DBC sejam registrados
para Jackson/SpringDoc (mesma razão que DTOs e entidades JPA já estavam no scan).

**Resultado:** binário nativo compilado via `Dockerfile.native` e executado com
`SPRING_PROFILES_ACTIVE=r2dbc` — perfil R2DBC funcional em native image sem necessidade
de hints adicionais. Os hints existentes no `NativeHints.kt` (incluindo o pacote `model`)
foram suficientes para cobrir o caminho R2DBC.

---

## Resumo das alterações por arquivo

| Arquivo | Alteração |
|---|---|
| `build.gradle.kts` | Toolchain JDK 25; JVM target 24; `runtimeOnly("spring-webmvc")` |
| `application.properties` | `web-application-type=reactive`; `bytecode.provider=none` |
| `Dockerfile.native` | Builder `25-muslib`; `--static --libc=musl`; runtime `distroless/static` |
| `NativeHints.kt` | 6 padrões de reflexão para Hibernate 7.x e SpringDoc; pacote `model` adicionado ao Padrão 6 |
| `build.gradle.kts` | `spring-boot-starter-data-r2dbc` + `r2dbc-h2` adicionados |
| `service/PessoaService.kt` | Convertida de classe para interface |
| `service/ConhecimentoService.kt` | Convertida de classe para interface |
| `service/PessoaServiceJpaImpl.kt` | Renomeada de `PessoaService`; `@Profile("!r2dbc")` adicionado |
| `service/ConhecimentoServiceJpaImpl.kt` | Renomeada de `ConhecimentoService`; `@Profile("!r2dbc")` adicionado |
| `service/PessoaServiceR2dbcImpl.kt` | Implementação R2DBC; `@Profile("r2dbc")` |
| `service/ConhecimentoServiceR2dbcImpl.kt` | Implementação R2DBC; `@Profile("r2dbc")` |
| `model/PessoaModel.kt` | Entidade R2DBC flat (sem associações) |
| `model/ConhecimentoModel.kt` | Entidade R2DBC flat |
| `model/PessoaConhecimentoModel.kt` | Join table com PK sintética |
| `repository/PessoaR2dbcRepository.kt` | `R2dbcRepository<PessoaModel>` com exists derivados |
| `repository/ConhecimentoR2dbcRepository.kt` | `R2dbcRepository<ConhecimentoModel>` |
| `repository/PessoaConhecimentoRepository.kt` | find/delete por `pessoaId` |
| `config/R2dbcConfig.kt` | Bean `TransactionalOperator` + `R2dbcMappingContext` com `forceQuote=false`; `@Profile("r2dbc")` |
| `resources/schema.sql` | DDL das 3 tabelas com `IF NOT EXISTS` |
| `resources/application-r2dbc.properties` | URL R2DBC + exclusões auto-config JPA/JDBC |
