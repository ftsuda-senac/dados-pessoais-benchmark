# Exemplos de Funcionalidades — WebFlux + GraalVM Native

Exemplos de implementação para ambos os projetos (`dados-pessoais-kotlin` e `dados-pessoais-java`), com suporte a WebFlux reativo e compilação nativa com GraalVM.

---

## 1. Mensageria com JMS (Filas e Tópicos)

JMS é uma API bloqueante. A estratégia é fazer uma ponte (bridge) para o mundo reativo usando `Sinks.Many` e `Schedulers.boundedElastic()` — o mesmo padrão já usado nos serviços JPA.

> **Nota sobre native image**: JMS clássico com ActiveMQ Artemis requer hints de reflexão extensos. Para produção com native image, prefira **Apache Kafka com `reactor-kafka`** (seção 1.3), que tem suporte reativo nativo e compatibilidade GraalVM de primeira classe.

### 1.1 Dependências

**Kotlin** (`build.gradle.kts`):
```kotlin
// JMS com ActiveMQ Artemis
implementation("org.springframework.boot:spring-boot-starter-artemis")

// OU Kafka (melhor para reactive + native)
implementation("org.springframework.kafka:spring-kafka")
implementation("io.projectreactor.kafka:reactor-kafka")
```

**Java** (`pom.xml`):
```xml
<!-- JMS com ActiveMQ Artemis -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-artemis</artifactId>
</dependency>

<!-- OU Kafka -->
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
</dependency>
<dependency>
    <groupId>io.projectreactor.kafka</groupId>
    <artifactId>reactor-kafka</artifactId>
</dependency>
```

**`application.properties`** (Artemis embutido para dev):
```properties
spring.artemis.mode=embedded
spring.artemis.embedded.enabled=true
```

### 1.2 Serviço JMS com Bridge Reativa

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.service

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.jms.TextMessage
import org.springframework.jms.annotation.JmsListener
import org.springframework.jms.core.JmsTemplate
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks
import reactor.core.scheduler.Schedulers

@Service
class PessoaMensagemService(
    private val jmsTemplate: JmsTemplate,
    private val objectMapper: ObjectMapper
) {
    companion object {
        const val FILA_PESSOAS = "fila.pessoas"
        const val TOPICO_EVENTOS = "topico.eventos.pessoas"
    }

    // Sink como bridge: JmsListener (thread bloqueante) → Flux (mundo reativo)
    private val sink: Sinks.Many<PessoaResponseDTO> =
        Sinks.many().multicast().onBackpressureBuffer()

    // Envio reativo — usa o mesmo padrão do JPA: fromCallable + boundedElastic
    fun enviarParaFila(pessoa: PessoaResponseDTO): Mono<Void> =
        Mono.fromCallable {
            jmsTemplate.send(FILA_PESSOAS) { session ->
                session.createTextMessage(objectMapper.writeValueAsString(pessoa))
            }
        }.subscribeOn(Schedulers.boundedElastic()).then()

    // Publicar em tópico (pub/sub)
    fun publicarEvento(evento: String): Mono<Void> =
        Mono.fromCallable {
            jmsTemplate.convertAndSend(TOPICO_EVENTOS, evento)
        }.subscribeOn(Schedulers.boundedElastic()).then()

    // @JmsListener roda em thread do container JMS; emite no Sink para cruzar para o mundo reativo
    @JmsListener(destination = FILA_PESSOAS)
    fun receberDaFila(message: TextMessage) {
        val pessoa = objectMapper.readValue(message.text, PessoaResponseDTO::class.java)
        sink.tryEmitNext(pessoa)
    }

    // Expõe como Flux — subscribers recebem mensagens conforme chegam
    fun fluxDePessoas(): Flux<PessoaResponseDTO> = sink.asFlux()
}
```

**Java**:
```java
package br.webmobi.dadospessoais.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.jms.TextMessage;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

@Service
public class PessoaMensagemService {

    private static final String FILA_PESSOAS = "fila.pessoas";
    private static final String TOPICO_EVENTOS = "topico.eventos.pessoas";

    private final JmsTemplate jmsTemplate;
    private final ObjectMapper objectMapper;
    private final Sinks.Many<PessoaResponseDTO> sink =
        Sinks.many().multicast().onBackpressureBuffer();

    public PessoaMensagemService(JmsTemplate jmsTemplate, ObjectMapper objectMapper) {
        this.jmsTemplate = jmsTemplate;
        this.objectMapper = objectMapper;
    }

    public Mono<Void> enviarParaFila(PessoaResponseDTO pessoa) {
        return Mono.fromCallable(() -> {
            jmsTemplate.send(FILA_PESSOAS, session ->
                session.createTextMessage(objectMapper.writeValueAsString(pessoa)));
            return null;
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    public Mono<Void> publicarEvento(String evento) {
        return Mono.fromCallable(() -> {
            jmsTemplate.convertAndSend(TOPICO_EVENTOS, evento);
            return null;
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    @JmsListener(destination = FILA_PESSOAS)
    public void receberDaFila(TextMessage message) throws Exception {
        var pessoa = objectMapper.readValue(message.getText(), PessoaResponseDTO.class);
        sink.tryEmitNext(pessoa);
    }

    public Flux<PessoaResponseDTO> fluxDePessoas() {
        return sink.asFlux();
    }
}
```

### 1.3 Alternativa Reativa: Kafka com `reactor-kafka`

```kotlin
// Kotlin — Producer reativo
@Service
class PessoaKafkaProducer(private val kafkaSender: KafkaSender<String, String>) {

    fun enviar(pessoa: PessoaResponseDTO): Mono<Void> {
        val json = objectMapper.writeValueAsString(pessoa)
        val record = SenderRecord.create(
            ProducerRecord("pessoas", pessoa.id.toString(), json), pessoa.id
        )
        return kafkaSender.send(Mono.just(record)).then()
    }
}

// Kotlin — Consumer reativo
@Service
class PessoaKafkaConsumer(private val kafkaReceiver: KafkaReceiver<String, String>) {

    fun consumir(): Flux<PessoaResponseDTO> =
        kafkaReceiver.receive()
            .map { objectMapper.readValue(it.value(), PessoaResponseDTO::class.java) }
}
```

### 1.4 GraalVM Native Hints para JMS

Adicionar ao `NativeHints.kt` / `NativeHints.java` existente:

**Kotlin**:
```kotlin
// No método registerHints() do NativeHints.kt existente:

// DTOs enviados via JMS precisam de reflexão para serialização Jackson
hints.reflection()
    .registerType(PessoaResponseDTO::class.java,
        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
        MemberCategory.INVOKE_PUBLIC_METHODS,
        MemberCategory.DECLARED_FIELDS)

// Interfaces JMS usadas via proxy dinâmico pelo Artemis
hints.proxies()
    .registerJdkProxy(jakarta.jms.Connection::class.java)
    .registerJdkProxy(jakarta.jms.Session::class.java)
    .registerJdkProxy(jakarta.jms.MessageProducer::class.java)
```

**Java**:
```java
// No método registerHints() do NativeHints.java existente:
hints.reflection()
    .registerType(PessoaResponseDTO.class,
        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
        MemberCategory.INVOKE_PUBLIC_METHODS,
        MemberCategory.DECLARED_FIELDS);

hints.proxies()
    .registerJdkProxy(jakarta.jms.Connection.class)
    .registerJdkProxy(jakarta.jms.Session.class)
    .registerJdkProxy(jakarta.jms.MessageProducer.class);
```

---

## 2. Funções Assíncronas

Em WebFlux, toda operação já é assíncrona por natureza. Os padrões abaixo não requerem hints extras para native image.

### 2.1 Execução Paralela com `Mono.zip`

Executa múltiplas chamadas reativas concorrentemente e combina os resultados:

**Kotlin**:
```kotlin
// Em qualquer serviço ou controller
fun buscarPessoaComConhecimentos(id: Long): Mono<Map<String, Any>> {
    val pessoaMono = pessoaService.buscarPorId(id)
    val conhecimentosMono = conhecimentoService.listarTodos().collectList()

    return Mono.zip(pessoaMono, conhecimentosMono) { pessoa, conhecimentos ->
        mapOf("pessoa" to pessoa, "todosConhecimentos" to conhecimentos)
    }
}
```

**Java**:
```java
public Mono<Map<String, Object>> buscarPessoaComConhecimentos(Long id) {
    var pessoaMono = pessoaService.buscarPorId(id);
    var conhecimentosMono = conhecimentoService.listarTodos().collectList();

    return Mono.zip(pessoaMono, conhecimentosMono,
        (pessoa, conhecimentos) -> Map.of(
            "pessoa", pessoa,
            "todosConhecimentos", conhecimentos
        ));
}
```

### 2.2 Fire-and-Forget (Efeito Colateral Assíncrono)

Executa uma operação secundária sem bloquear o fluxo principal:

**Kotlin**:
```kotlin
// Registra auditoria de forma assíncrona sem afetar a resposta ao cliente
override fun criar(dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
    Mono.fromCallable {
        transactionTemplate.execute { /* salva no banco */ }!!
    }
    .subscribeOn(Schedulers.boundedElastic())
    .doOnSuccess { pessoa ->
        // fire-and-forget: falha aqui não propaga para o caller
        auditService.registrar("pessoa.criada", pessoa.id)
            .subscribeOn(Schedulers.boundedElastic())
            .subscribe(
                { /* sucesso */ },
                { ex -> log.warn("Falha na auditoria: ${ex.message}") }
            )
    }
```

**Java**:
```java
@Override
public Mono<PessoaResponseDTO> criar(PessoaRequestDTO dto) {
    return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            /* salva no banco */
            return toResponseDTO(pessoaRepository.save(pessoa));
        }))
        .subscribeOn(Schedulers.boundedElastic())
        .doOnSuccess(pessoa ->
            auditService.registrar("pessoa.criada", pessoa.id())
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(null, ex -> log.warn("Falha na auditoria: {}", ex.getMessage()))
        );
}
```

### 2.3 Tarefas Agendadas com `@Scheduled`

`@Scheduled` é compatível com native image. Habilitar com `@EnableScheduling` na classe de configuração.

**Kotlin**:
```kotlin
@Component
class TarefasAgendadas(private val pessoaService: PessoaService) {

    // Roda toda madrugada às 2h
    @Scheduled(cron = "0 0 2 * * *")
    fun sincronizarCadastros() {
        // @Scheduled roda em thread dedicada — subscribe() é seguro aqui
        pessoaService.listarTodos()
            .doOnNext { pessoa -> /* processa */ }
            .subscribe()
    }

    // Roda a cada 30 segundos com taxa fixa
    @Scheduled(fixedRate = 30_000)
    fun verificarIntegridade() {
        pessoaService.listarTodos()
            .count()
            .subscribe { total -> log.info("Total de pessoas: $total") }
    }
}
```

**Java**:
```java
@Component
public class TarefasAgendadas {

    private final PessoaService pessoaService;

    @Scheduled(cron = "0 0 2 * * *")
    public void sincronizarCadastros() {
        pessoaService.listarTodos()
            .doOnNext(pessoa -> { /* processa */ })
            .subscribe();
    }

    @Scheduled(fixedRate = 30_000)
    public void verificarIntegridade() {
        pessoaService.listarTodos()
            .count()
            .subscribe(total -> log.info("Total de pessoas: {}", total));
    }
}
```

Habilitar no `@SpringBootApplication` ou em uma `@Configuration`:

```kotlin
// Kotlin
@SpringBootApplication
@EnableScheduling
class DadosPessoaisApplication
```

```java
// Java
@SpringBootApplication
@EnableScheduling
public class DadosPessoaisApplication { ... }
```

### 2.4 Paralelismo com `Flux.parallel()`

Para processar uma coleção em paralelo:

**Kotlin**:
```kotlin
fun processarTodosEmParalelo(): Flux<String> =
    pessoaService.listarTodos()
        .parallel(4)                                    // 4 rails paralelos
        .runOn(Schedulers.boundedElastic())
        .map { pessoa -> processarPessoa(pessoa) }      // cada rail executa em thread separada
        .sequential()                                   // volta ao Flux sequencial
```

**Java**:
```java
public Flux<String> processarTodosEmParalelo() {
    return pessoaService.listarTodos()
        .parallel(4)
        .runOn(Schedulers.boundedElastic())
        .map(pessoa -> processarPessoa(pessoa))
        .sequential();
}
```

---

## 3. Acesso a Serviços HTTP Externos

`WebClient` (já incluso em `spring-boot-starter-webflux`) é o cliente HTTP reativo. Em Spring Boot 4, `@HttpExchange` permite declarar clientes de forma análoga a repositórios Spring Data.

### 3.1 Configuração do `WebClient`

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient

@Configuration
class WebClientConfig {

    @Bean
    fun viaCepClient(builder: WebClient.Builder): WebClient =
        builder
            .baseUrl("https://viacep.com.br")
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .codecs { it.defaultCodecs().maxInMemorySize(512 * 1024) }
            .build()
}
```

**Java**:
```java
package br.webmobi.dadospessoais.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class WebClientConfig {

    @Bean
    public WebClient viaCepClient(WebClient.Builder builder) {
        return builder
            .baseUrl("https://viacep.com.br")
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .codecs(c -> c.defaultCodecs().maxInMemorySize(512 * 1024))
            .build();
    }
}
```

### 3.2 Cliente Declarativo com `@HttpExchange`

A abordagem preferida em Spring Boot 4: define a interface, Spring gera o proxy automaticamente.

**DTO** (compartilhado entre Kotlin e Java):
```kotlin
// Kotlin
data class EnderecoDTO(
    val cep: String,
    val logradouro: String,
    val bairro: String,
    val localidade: String,
    val uf: String
)
```

```java
// Java
public record EnderecoDTO(
    String cep,
    String logradouro,
    String bairro,
    String localidade,
    String uf
) {}
```

**Interface do cliente**:

```kotlin
// Kotlin
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.service.annotation.GetExchange
import org.springframework.web.service.annotation.HttpExchange
import reactor.core.publisher.Mono

@HttpExchange("/ws")
interface ViaCepClient {

    @GetExchange("/{cep}/json/")
    fun buscarPorCep(@PathVariable cep: String): Mono<EnderecoDTO>
}
```

```java
// Java
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import reactor.core.publisher.Mono;

@HttpExchange("/ws")
public interface ViaCepClient {

    @GetExchange("/{cep}/json/")
    Mono<EnderecoDTO> buscarPorCep(@PathVariable String cep);
}
```

**Registro do proxy** (no `WebClientConfig` já existente):

```kotlin
// Kotlin
import org.springframework.web.reactive.function.client.support.WebClientAdapter
import org.springframework.web.service.invoker.HttpServiceProxyFactory

@Bean
fun viaCepHttpClient(builder: WebClient.Builder): ViaCepClient {
    val client = builder.baseUrl("https://viacep.com.br").build()
    return HttpServiceProxyFactory
        .builderFor(WebClientAdapter.create(client))
        .build()
        .createClient(ViaCepClient::class.java)
}
```

```java
// Java
import org.springframework.web.reactive.function.client.support.WebClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Bean
public ViaCepClient viaCepHttpClient(WebClient.Builder builder) {
    var client = builder.baseUrl("https://viacep.com.br").build();
    return HttpServiceProxyFactory
        .builderFor(WebClientAdapter.create(client))
        .build()
        .createClient(ViaCepClient.class);
}
```

**Uso em serviço**:
```kotlin
// Kotlin
@Service
class EnderecoService(private val viaCepClient: ViaCepClient) {

    fun buscarEndereco(cep: String): Mono<EnderecoDTO> =
        viaCepClient.buscarPorCep(cep)
            .onErrorMap { ex -> RegraNegocioException("CEP inválido ou não encontrado: $cep") }
}
```

### 3.3 GraalVM Native Hints para `@HttpExchange`

O proxy JDK gerado para a interface e o DTO de resposta precisam de registro. Adicionar ao `NativeHints.kt` / `NativeHints.java` existente:

**Kotlin**:
```kotlin
// No registerHints():
hints.proxies().registerJdkProxy(ViaCepClient::class.java)

hints.reflection()
    .registerType(EnderecoDTO::class.java,
        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
        MemberCategory.INVOKE_PUBLIC_METHODS,
        MemberCategory.DECLARED_FIELDS)

// Tipo array para compatibilidade com SpringDoc (padrão 6 já coberto pelo NativeHints existente
// se EnderecoDTO estiver no pacote br.webmobi.dadospessoais.dto)
```

**Java**:
```java
hints.proxies().registerJdkProxy(ViaCepClient.class);

hints.reflection()
    .registerType(EnderecoDTO.class,
        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
        MemberCategory.INVOKE_PUBLIC_METHODS,
        MemberCategory.DECLARED_FIELDS);
```

---

## 4. Acesso a Módulos Externos via RPC (gRPC)

gRPC é o protocolo padrão para comunicação síncrona entre serviços. Use `reactor-grpc` para stubs reativos compatíveis com WebFlux.

> **Compatibilidade native**: `grpc-spring-boot-starter` 3.x tem suporte parcial a GraalVM native image. Teste cuidadosamente o build nativo e adicione hints para todas as classes geradas pelo protobuf.

### 4.1 Dependências

**Kotlin** (`build.gradle.kts`):
```kotlin
plugins {
    id("com.google.protobuf") version "0.9.4"
}

dependencies {
    implementation("net.devh:grpc-spring-boot-starter:3.1.0.RELEASE")
    implementation("io.projectreactor.grpc:reactor-grpc-stub:1.2.4")
    implementation("com.salesforce.servicelibs:reactor-grpc:1.2.4")
    // protobuf runtime (versão gerenciada pelo grpc-spring-boot-starter)
    implementation("com.google.protobuf:protobuf-java")
}

protobuf {
    protoc { artifact = "com.google.protobuf:protoc:4.28.3" }
    plugins {
        id("grpc") { artifact = "io.grpc:protoc-gen-grpc-java:1.68.0" }
        id("reactor") { artifact = "com.salesforce.servicelibs:reactor-grpc:1.2.4:jdk8@jar" }
    }
    generateProtoTasks {
        all().forEach { task ->
            task.plugins { id("grpc"); id("reactor") }
        }
    }
}
```

**Java** (`pom.xml`):
```xml
<dependency>
    <groupId>net.devh</groupId>
    <artifactId>grpc-spring-boot-starter</artifactId>
    <version>3.1.0.RELEASE</version>
</dependency>
<dependency>
    <groupId>io.projectreactor.grpc</groupId>
    <artifactId>reactor-grpc-stub</artifactId>
    <version>1.2.4</version>
</dependency>

<!-- Plugin de geração de código no pom.xml -->
<!-- Adicionar no <build><plugins>: -->
<!--
<plugin>
    <groupId>io.github.ascopes</groupId>
    <artifactId>protobuf-maven-plugin</artifactId>
    <version>3.0.0</version>
    <configuration>
        <protocVersion>4.28.3</protocVersion>
        <binaryMavenPlugins>
            <binaryMavenPlugin>
                <groupId>io.grpc</groupId>
                <artifactId>protoc-gen-grpc-java</artifactId>
                <version>1.68.0</version>
            </binaryMavenPlugin>
        </binaryMavenPlugins>
    </configuration>
    <executions>
        <execution><goals><goal>generate</goal></goals></execution>
    </executions>
</plugin>
-->
```

### 4.2 Definição Proto

```protobuf
// src/main/proto/pessoa_rpc.proto
syntax = "proto3";
option java_package = "br.webmobi.dadospessoais.grpc";
option java_multiple_files = true;

service PessoaRpc {
    rpc BuscarPorId (BuscarRequest) returns (PessoaProto);
    rpc Listar (ListarRequest) returns (stream PessoaProto);
}

message BuscarRequest { int64 id = 1; }
message ListarRequest {}

message PessoaProto {
    int64 id = 1;
    string username = 2;
    string nome_completo = 3;
    string email = 4;
}
```

### 4.3 Servidor gRPC (expõe o serviço)

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.grpc

import br.webmobi.dadospessoais.service.PessoaService
import net.devh.boot.grpc.server.service.GrpcService
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@GrpcService
class PessoaGrpcServer(private val pessoaService: PessoaService)
    : ReactorPessoaRpcGrpc.PessoaRpcImplBase() {

    override fun buscarPorId(request: Mono<BuscarRequest>): Mono<PessoaProto> =
        request.flatMap { req ->
            pessoaService.buscarPorId(req.id)
                .map { pessoa ->
                    PessoaProto.newBuilder()
                        .setId(pessoa.id ?: 0)
                        .setUsername(pessoa.username)
                        .setNomeCompleto(pessoa.nomeCompleto)
                        .setEmail(pessoa.email)
                        .build()
                }
        }

    override fun listar(request: Mono<ListarRequest>): Flux<PessoaProto> =
        pessoaService.listarTodos()
            .map { pessoa ->
                PessoaProto.newBuilder()
                    .setId(pessoa.id ?: 0)
                    .setUsername(pessoa.username)
                    .setNomeCompleto(pessoa.nomeCompleto)
                    .build()
            }
}
```

**Java**:
```java
package br.webmobi.dadospessoais.grpc;

import br.webmobi.dadospessoais.service.PessoaService;
import net.devh.boot.grpc.server.service.GrpcService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@GrpcService
public class PessoaGrpcServer extends ReactorPessoaRpcGrpc.PessoaRpcImplBase {

    private final PessoaService pessoaService;

    public PessoaGrpcServer(PessoaService pessoaService) {
        this.pessoaService = pessoaService;
    }

    @Override
    public Mono<PessoaProto> buscarPorId(Mono<BuscarRequest> request) {
        return request.flatMap(req ->
            pessoaService.buscarPorId(req.getId())
                .map(pessoa -> PessoaProto.newBuilder()
                    .setId(pessoa.id() != null ? pessoa.id() : 0)
                    .setUsername(pessoa.username())
                    .setNomeCompleto(pessoa.nomeCompleto())
                    .setEmail(pessoa.email())
                    .build())
        );
    }

    @Override
    public Flux<PessoaProto> listar(Mono<ListarRequest> request) {
        return pessoaService.listarTodos()
            .map(pessoa -> PessoaProto.newBuilder()
                .setId(pessoa.id() != null ? pessoa.id() : 0)
                .setUsername(pessoa.username())
                .setNomeCompleto(pessoa.nomeCompleto())
                .build());
    }
}
```

### 4.4 Cliente gRPC (consome o serviço remoto)

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.grpc.BuscarRequest
import br.webmobi.dadospessoais.grpc.ListarRequest
import br.webmobi.dadospessoais.grpc.ReactorPessoaRpcGrpc
import net.devh.boot.grpc.client.inject.GrpcClient
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@Service
class PessoaRpcClient {

    @GrpcClient("pessoa-service")   // nome do canal em grpc.client.pessoa-service.address
    private lateinit var stub: ReactorPessoaRpcGrpc.ReactorPessoaRpcStub

    fun buscarPorId(id: Long): Mono<PessoaResponseDTO> =
        stub.buscarPorId(BuscarRequest.newBuilder().setId(id).build())
            .map { proto ->
                PessoaResponseDTO(
                    id = proto.id,
                    username = proto.username,
                    nomeCompleto = proto.nomeCompleto,
                    email = proto.email,
                    dataNascimento = null,
                    telefone = null,
                    conhecimentos = emptyList()
                )
            }

    fun listarTodos(): Flux<PessoaResponseDTO> =
        stub.listar(ListarRequest.getDefaultInstance())
            .map { proto ->
                PessoaResponseDTO(
                    id = proto.id,
                    username = proto.username,
                    nomeCompleto = proto.nomeCompleto,
                    email = proto.email,
                    dataNascimento = null,
                    telefone = null,
                    conhecimentos = emptyList()
                )
            }
}
```

**Java**:
```java
@Service
public class PessoaRpcClient {

    @GrpcClient("pessoa-service")
    private ReactorPessoaRpcGrpc.ReactorPessoaRpcStub stub;

    public Mono<PessoaResponseDTO> buscarPorId(Long id) {
        return stub.buscarPorId(BuscarRequest.newBuilder().setId(id).build())
            .map(proto -> new PessoaResponseDTO(
                proto.getId(), proto.getUsername(), proto.getNomeCompleto(),
                proto.getEmail(), null, null, List.of()
            ));
    }

    public Flux<PessoaResponseDTO> listarTodos() {
        return stub.listar(ListarRequest.getDefaultInstance())
            .map(proto -> new PessoaResponseDTO(
                proto.getId(), proto.getUsername(), proto.getNomeCompleto(),
                proto.getEmail(), null, null, List.of()
            ));
    }
}
```

**`application.properties`** (configuração do canal):
```properties
grpc.server.port=9090
grpc.client.pessoa-service.address=static://localhost:9090
grpc.client.pessoa-service.negotiation-type=plaintext
```

### 4.5 GraalVM Native Hints para gRPC

```kotlin
// Kotlin — em NativeHints.kt
// Escanear o pacote gerado pelo protobuf
for (pkg in listOf("br.webmobi.dadospessoais.grpc")) {
    val scanner = newScanner(cl)
    scanner.addIncludeFilter { _, _ -> true }
    scanner.findCandidateComponents(pkg).forEach { bd ->
        try {
            registerClass(hints, bd.beanClassName!!, cl)
        } catch (_: Exception) {}
    }
}
// Recursos proto embutidos no classpath
hints.resources().registerPattern("*.proto")
hints.resources().registerPattern("google/protobuf/*.proto")
```

```java
// Java — em NativeHints.java
// Registrar manualmente cada mensagem gerada pelo protobuf
for (Class<?> protoClass : List.of(
    PessoaProto.class, BuscarRequest.class, ListarRequest.class
)) {
    hints.reflection().registerType(protoClass,
        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
        MemberCategory.INVOKE_PUBLIC_METHODS,
        MemberCategory.DECLARED_FIELDS);
}
hints.resources().registerPattern("*.proto");
```

---

## 5. JWT e Autorização na Camada de Serviço

### 5.1 Dependências

Adicionar ao que já existe (o projeto já tem `spring-boot-starter-security`):

**Kotlin** (`build.gradle.kts`):
```kotlin
// JWT via Nimbus (biblioteca usada internamente pelo Spring Security — melhor suporte native)
implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
// Inclui spring-security-oauth2-jose (Nimbus JOSE+JWT) e spring-security-oauth2-resource-server
```

**Java** (`pom.xml`):
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
</dependency>
```

**`application.properties`**:
```properties
app.jwt.secret=minha-chave-secreta-minimo-256-bits-para-hmac-sha256
```

### 5.2 `SecurityConfig` Atualizado

Substitui o `SecurityConfig` existente (que faz `permitAll()`) para adicionar validação JWT e autorização.

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.method.configuration.EnableReactiveMethodSecurity
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter
import org.springframework.security.web.server.SecurityWebFilterChain
import reactor.core.publisher.Flux
import javax.crypto.spec.SecretKeySpec

@Configuration
@EnableWebFluxSecurity
@EnableReactiveMethodSecurity   // habilita @PreAuthorize nos @Service
class SecurityConfig {

    @Value("\${app.jwt.secret}")
    private lateinit var jwtSecret: String

    @Bean
    fun securityWebFilterChain(http: ServerHttpSecurity): SecurityWebFilterChain =
        http
            .csrf { it.disable() }
            .authorizeExchange { exchanges ->
                exchanges
                    // Rotas públicas
                    .pathMatchers(HttpMethod.GET, "/conhecimentos").permitAll()
                    .pathMatchers("/auth/**").permitAll()
                    .pathMatchers("/v3/api-docs/**", "/swagger-ui/**").permitAll()
                    .pathMatchers("/actuator/health").permitAll()
                    // Tudo mais requer autenticação
                    .anyExchange().authenticated()
            }
            .oauth2ResourceServer { oauth2 ->
                oauth2.jwt { jwt ->
                    jwt.jwtDecoder(jwtDecoder())
                    jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())
                }
            }
            .build()

    @Bean
    fun jwtDecoder(): ReactiveJwtDecoder {
        val key = SecretKeySpec(jwtSecret.toByteArray(Charsets.UTF_8), "HmacSHA256")
        return NimbusReactiveJwtDecoder.withSecretKey(key).build()
    }

    // Converte o claim "roles" do JWT → GrantedAuthority com prefixo ROLE_
    @Bean
    fun jwtAuthenticationConverter(): ReactiveJwtAuthenticationConverter {
        val grantedAuthoritiesConverter = JwtGrantedAuthoritiesConverter().apply {
            setAuthoritiesClaimName("roles")
            setAuthorityPrefix("ROLE_")
        }
        return ReactiveJwtAuthenticationConverter().apply {
            setJwtGrantedAuthoritiesConverter { jwt ->
                Flux.fromIterable(grantedAuthoritiesConverter.convert(jwt) ?: emptyList())
            }
        }
    }
}
```

**Java**:
```java
package br.webmobi.dadospessoais.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableReactiveMethodSecurity;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import reactor.core.publisher.Flux;
import javax.crypto.spec.SecretKeySpec;

@Configuration
@EnableWebFluxSecurity
@EnableReactiveMethodSecurity
public class SecurityConfig {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .authorizeExchange(ex -> ex
                .pathMatchers(HttpMethod.GET, "/conhecimentos").permitAll()
                .pathMatchers("/auth/**").permitAll()
                .pathMatchers("/v3/api-docs/**", "/swagger-ui/**").permitAll()
                .pathMatchers("/actuator/health").permitAll()
                .anyExchange().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt
                    .jwtDecoder(jwtDecoder())
                    .jwtAuthenticationConverter(jwtAuthenticationConverter())
                )
            )
            .build();
    }

    @Bean
    public ReactiveJwtDecoder jwtDecoder() {
        var key = new SecretKeySpec(jwtSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256");
        return NimbusReactiveJwtDecoder.withSecretKey(key).build();
    }

    @Bean
    public ReactiveJwtAuthenticationConverter jwtAuthenticationConverter() {
        var grantedAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();
        grantedAuthoritiesConverter.setAuthoritiesClaimName("roles");
        grantedAuthoritiesConverter.setAuthorityPrefix("ROLE_");

        var converter = new ReactiveJwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt ->
            Flux.fromIterable(grantedAuthoritiesConverter.convert(jwt) != null
                ? grantedAuthoritiesConverter.convert(jwt)
                : java.util.List.of())
        );
        return converter;
    }
}
```

### 5.3 Serviço de Geração de JWT

Necessário para o endpoint de login emitir tokens. Use Nimbus (mesmo provider do Spring Security) para consistência.

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.service

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.MACSigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.util.Date
import javax.crypto.spec.SecretKeySpec

@Service
class JwtService {

    @Value("\${app.jwt.secret}")
    private lateinit var jwtSecret: String

    private val expirationMs = 3_600_000L  // 1 hora

    fun gerarToken(username: String, roles: List<String>): Mono<String> =
        Mono.fromCallable {
            val key = SecretKeySpec(jwtSecret.toByteArray(Charsets.UTF_8), "HmacSHA256")
            val now = System.currentTimeMillis()

            val claims = JWTClaimsSet.Builder()
                .subject(username)
                .claim("roles", roles)
                .issueTime(Date(now))
                .expirationTime(Date(now + expirationMs))
                .build()

            val jwt = SignedJWT(JWSHeader(JWSAlgorithm.HS256), claims)
            jwt.sign(MACSigner(key))
            jwt.serialize()
        }.subscribeOn(Schedulers.boundedElastic())
}
```

**Java**:
```java
package br.webmobi.dadospessoais.service;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import javax.crypto.spec.SecretKeySpec;
import java.util.Date;
import java.util.List;

@Service
public class JwtService {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private static final long EXPIRATION_MS = 3_600_000L;

    public Mono<String> gerarToken(String username, List<String> roles) {
        return Mono.fromCallable(() -> {
            var key = new SecretKeySpec(
                jwtSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256");
            long now = System.currentTimeMillis();

            var claims = new JWTClaimsSet.Builder()
                .subject(username)
                .claim("roles", roles)
                .issueTime(new Date(now))
                .expirationTime(new Date(now + EXPIRATION_MS))
                .build();

            var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner(key));
            return jwt.serialize();
        }).subscribeOn(Schedulers.boundedElastic());
    }
}
```

### 5.4 Endpoint de Login (Controller)

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.controller

import org.springframework.http.ResponseEntity
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.*
import reactor.core.publisher.Mono

data class LoginRequest(val username: String, val senha: String)
data class TokenResponse(val token: String)

@RestController
@RequestMapping("/auth")
class AuthController(
    private val pessoaService: PessoaService,
    private val jwtService: JwtService,
    private val passwordEncoder: PasswordEncoder
) {

    @PostMapping("/login")
    fun login(@RequestBody request: LoginRequest): Mono<ResponseEntity<TokenResponse>> =
        pessoaService.buscarPorUsername(request.username)
            .filter { passwordEncoder.matches(request.senha, it.senha) }
            .switchIfEmpty(Mono.error(RecursoNaoEncontradoException("Credenciais inválidas")))
            .flatMap { pessoa ->
                jwtService.gerarToken(pessoa.username, listOf("USER"))
            }
            .map { token -> ResponseEntity.ok(TokenResponse(token)) }
}
```

### 5.5 Autorização na Camada de Serviço com `@PreAuthorize`

Aplica-se diretamente nos métodos da implementação do serviço:

**Kotlin** (em `PessoaServiceJpaImpl.kt` e `PessoaServiceR2dbcImpl.kt`):
```kotlin
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.context.ReactiveSecurityContextHolder

// Somente ADMIN pode deletar
@PreAuthorize("hasRole('ADMIN')")
override fun deletar(id: Long): Mono<Void> =
    Mono.fromCallable { /* ... código existente ... */ }
        .subscribeOn(Schedulers.boundedElastic()).then()

// USER ou ADMIN podem listar
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
override fun listarTodos(): Flux<PessoaResponseDTO> =
    Mono.fromCallable { pessoaRepository.findAll() }
        .subscribeOn(Schedulers.boundedElastic())
        .flatMapMany { Flux.fromIterable(it) }
        .map { it.toResponseDTO() }

// Usuário autenticado acessa apenas o próprio perfil
@PreAuthorize("isAuthenticated()")
fun meuPerfil(): Mono<PessoaResponseDTO> =
    ReactiveSecurityContextHolder.getContext()
        .map { it.authentication.name }
        .flatMap { username -> buscarPorUsername(username) }

// Restrição por dados: somente o próprio usuário ou ADMIN pode atualizar
@PreAuthorize("hasRole('ADMIN') or #dto.username == authentication.name")
override fun atualizar(id: Long, dto: PessoaUpdateDTO): Mono<PessoaResponseDTO> =
    Mono.fromCallable { /* ... código existente ... */ }
        .subscribeOn(Schedulers.boundedElastic())
```

**Java** (em `PessoaServiceJpaImpl.java` e `PessoaServiceR2dbcImpl.java`):
```java
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;

@PreAuthorize("hasRole('ADMIN')")
@Override
public Mono<Void> deletar(Long id) {
    return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
        /* ... código existente ... */
        return true;
    })).subscribeOn(Schedulers.boundedElastic()).then();
}

@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Override
public Flux<PessoaResponseDTO> listarTodos() {
    return Mono.fromCallable(() -> pessoaRepository.findAll())
        .subscribeOn(Schedulers.boundedElastic())
        .flatMapMany(Flux::fromIterable)
        .map(this::toResponseDTO);
}

@PreAuthorize("isAuthenticated()")
public Mono<PessoaResponseDTO> meuPerfil() {
    return ReactiveSecurityContextHolder.getContext()
        .map(ctx -> ctx.getAuthentication().getName())
        .flatMap(this::buscarPorUsername);
}
```

### 5.6 GraalVM Native Hints para JWT

`spring-boot-starter-oauth2-resource-server` já inclui hints para Nimbus internamente — nenhum hint adicional é necessário para o fluxo básico de validação JWT.

Se usar `JwtGrantedAuthoritiesConverter` customizado ou claims extras, verificar se as classes de claims estão registradas:

```kotlin
// Kotlin — apenas se necessário (Nimbus já registra os types básicos)
hints.reflection()
    .registerType(com.nimbusds.jwt.JWTClaimsSet::class.java,
        MemberCategory.INVOKE_PUBLIC_METHODS)
```

---

## 6. Controle de Transações com R2DBC e WebFlux

No JPA, `@Transactional` demarca fronteiras de transação via contexto de thread (`ThreadLocal`). No R2DBC, o contexto transacional é propagado pelo `SubscriberContext` do Reactor — **não há `ThreadLocal`**, então as regras são diferentes.

Spring Boot auto-configura `R2dbcTransactionManager` quando R2DBC está no classpath, habilitando tanto `@Transactional` quanto `TransactionalOperator`. Nenhuma configuração adicional é necessária.

> **Regra fundamental**: nunca use `subscribeOn()` dentro de um pipeline anotado com `@Transactional` no R2DBC. Trocar de thread quebra o contexto transacional do Reactor.

### 6.1 `@Transactional` Reativo

O mesmo `@Transactional` do JPA funciona com R2DBC via AOP reativo. O Spring intercepta o método, abre a transação no contexto do Reactor e confirma ou reverte quando o `Mono`/`Flux` completa ou falha.

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@Service
class PessoaServiceR2dbcImpl(
    private val pessoaRepository: PessoaR2dbcRepository,
    private val pessoaConhecimentoRepository: PessoaConhecimentoR2dbcRepository
) : PessoaService {

    // readOnly = true: hint para o driver abrir transação somente-leitura (sem lock de escrita)
    @Transactional(readOnly = true)
    override fun listarTodos(): Flux<PessoaResponseDTO> =
        pessoaRepository.findAll()
            .map { it.toResponseDTO() }

    // Escrita simples — commit automático ao completar, rollback automático em erro
    @Transactional
    override fun criar(dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
        pessoaRepository.save(dto.toEntity())
            .map { it.toResponseDTO() }

    // Operação composta: múltiplas escritas na mesma transação
    // Qualquer erro em qualquer etapa reverte tudo automaticamente
    @Transactional
    fun criarComConhecimentos(dto: PessoaRequestDTO, idConhecimentos: List<Long>): Mono<PessoaResponseDTO> =
        pessoaRepository.save(dto.toEntity())
            .flatMap { pessoaSalva ->
                Flux.fromIterable(idConhecimentos)
                    .flatMap { idConhec ->
                        pessoaConhecimentoRepository.save(
                            PessoaConhecimento(pessoaSalva.id!!, idConhec)
                        )
                    }
                    .then(Mono.just(pessoaSalva))
            }
            .map { it.toResponseDTO() }

    // ERRADO com R2DBC: subscribeOn() troca de thread e perde o contexto transacional
    // @Transactional
    // fun errado(): Mono<PessoaResponseDTO> =
    //     Mono.fromCallable { ... }
    //         .subscribeOn(Schedulers.boundedElastic())  // ← quebra a transação R2DBC
}
```

**Java**:
```java
package br.webmobi.dadospessoais.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;

@Service
public class PessoaServiceR2dbcImpl implements PessoaService {

    private final PessoaR2dbcRepository pessoaRepository;
    private final PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository;

    public PessoaServiceR2dbcImpl(PessoaR2dbcRepository pessoaRepository,
                                   PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository) {
        this.pessoaRepository = pessoaRepository;
        this.pessoaConhecimentoRepository = pessoaConhecimentoRepository;
    }

    @Transactional(readOnly = true)
    @Override
    public Flux<PessoaResponseDTO> listarTodos() {
        return pessoaRepository.findAll()
            .map(this::toResponseDTO);
    }

    @Transactional
    @Override
    public Mono<PessoaResponseDTO> criar(PessoaRequestDTO dto) {
        return pessoaRepository.save(toEntity(dto))
            .map(this::toResponseDTO);
    }

    @Transactional
    public Mono<PessoaResponseDTO> criarComConhecimentos(PessoaRequestDTO dto, List<Long> idConhecimentos) {
        return pessoaRepository.save(toEntity(dto))
            .flatMap(pessoaSalva ->
                Flux.fromIterable(idConhecimentos)
                    .flatMap(idConhec ->
                        pessoaConhecimentoRepository.save(
                            new PessoaConhecimento(pessoaSalva.getId(), idConhec)
                        )
                    )
                    .then(Mono.just(pessoaSalva))
            )
            .map(this::toResponseDTO);
    }
}
```

### 6.2 `TransactionalOperator` — Controle Programático

`TransactionalOperator` é o equivalente reativo de `TransactionTemplate`. Use quando precisar de controle mais fino: aplicar a transação diretamente no pipeline sem depender de AOP, ou quando o método não puder ser interceptado (ex.: lambdas, chamadas internas, `@Bean` não proxiado).

Spring Boot injeta `TransactionalOperator` automaticamente quando `R2dbcTransactionManager` está configurado.

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.service

import org.springframework.stereotype.Service
import org.springframework.transaction.reactive.TransactionalOperator
import reactor.core.publisher.Mono

@Service
class PessoaServiceR2dbcImpl(
    private val pessoaRepository: PessoaR2dbcRepository,
    private val pessoaConhecimentoRepository: PessoaConhecimentoR2dbcRepository,
    private val tx: TransactionalOperator       // injetado automaticamente pelo Spring Boot
) : PessoaService {

    // .as(tx::transactional) envolve o Mono/Flux inteiro em uma transação
    override fun criar(dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
        pessoaRepository.save(dto.toEntity())
            .map { it.toResponseDTO() }
            .`as`(tx::transactional)

    // Operação composta — equivalente ao @Transactional, mas sem AOP
    fun transferirConhecimento(origem: Long, destino: Long, conhecimentoId: Long): Mono<Void> {
        val remover = pessoaConhecimentoRepository
            .deleteByPessoaIdAndConhecimentoId(origem, conhecimentoId)
        val adicionar = pessoaConhecimentoRepository
            .save(PessoaConhecimento(destino, conhecimentoId))

        // Toda a cadeia — remoção + inserção — ocorre em uma transação única
        return remover
            .then(adicionar)
            .then()
            .`as`(tx::transactional)
    }

    // Rollback explícito: emitir erro dentro do pipeline reverte automaticamente
    fun criarComValidacao(dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
        pessoaRepository.existsByUsername(dto.username)
            .flatMap { existe ->
                if (existe)
                    Mono.error(RegraNegocioException("Username já cadastrado"))
                else
                    pessoaRepository.save(dto.toEntity()).map { it.toResponseDTO() }
            }
            .`as`(tx::transactional)    // erro em qualquer etapa = rollback
}
```

**Java**:
```java
package br.webmobi.dadospessoais.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

@Service
public class PessoaServiceR2dbcImpl implements PessoaService {

    private final PessoaR2dbcRepository pessoaRepository;
    private final PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository;
    private final TransactionalOperator tx;

    public PessoaServiceR2dbcImpl(PessoaR2dbcRepository pessoaRepository,
                                   PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository,
                                   TransactionalOperator tx) {
        this.pessoaRepository = pessoaRepository;
        this.pessoaConhecimentoRepository = pessoaConhecimentoRepository;
        this.tx = tx;
    }

    @Override
    public Mono<PessoaResponseDTO> criar(PessoaRequestDTO dto) {
        return pessoaRepository.save(toEntity(dto))
            .map(this::toResponseDTO)
            .as(tx::transactional);
    }

    public Mono<Void> transferirConhecimento(Long origem, Long destino, Long conhecimentoId) {
        var remover = pessoaConhecimentoRepository
            .deleteByPessoaIdAndConhecimentoId(origem, conhecimentoId);
        var adicionar = pessoaConhecimentoRepository
            .save(new PessoaConhecimento(destino, conhecimentoId));

        return remover
            .then(adicionar)
            .then()
            .as(tx::transactional);
    }

    public Mono<PessoaResponseDTO> criarComValidacao(PessoaRequestDTO dto) {
        return pessoaRepository.existsByUsername(dto.username())
            .flatMap(existe -> existe
                ? Mono.error(new RegraNegocioException("Username já cadastrado"))
                : pessoaRepository.save(toEntity(dto)).map(this::toResponseDTO)
            )
            .as(tx::transactional);
    }
}
```

### 6.3 Propagação de Transações

R2DBC suporta os mesmos atributos de propagação do `@Transactional`, com exceção de `NESTED` (savepoints não são suportados pela especificação R2DBC). Use `REQUIRES_NEW` para isolar operações secundárias, como auditoria.

**Kotlin**:
```kotlin
import org.springframework.transaction.annotation.Propagation

@Service
class AuditoriaService(private val auditoriaRepository: AuditoriaR2dbcRepository) {

    // REQUIRES_NEW: suspende a transação externa e abre uma nova transação independente.
    // O log de auditoria é persistido mesmo que a transação principal faça rollback.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun registrar(evento: String, pessoaId: Long): Mono<Void> =
        auditoriaRepository.save(LogAuditoria(evento, pessoaId)).then()
}

@Service
class PessoaServiceR2dbcImpl(
    private val pessoaRepository: PessoaR2dbcRepository,
    private val auditoriaService: AuditoriaService
) : PessoaService {

    @Transactional
    override fun deletar(id: Long): Mono<Void> =
        pessoaRepository.deleteById(id)
            .then(auditoriaService.registrar("pessoa.deletada", id))
}
```

**Java**:
```java
import org.springframework.transaction.annotation.Propagation;

@Service
public class AuditoriaService {

    private final AuditoriaR2dbcRepository auditoriaRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Mono<Void> registrar(String evento, Long pessoaId) {
        return auditoriaRepository.save(new LogAuditoria(evento, pessoaId)).then();
    }
}

@Service
public class PessoaServiceR2dbcImpl implements PessoaService {

    @Transactional
    @Override
    public Mono<Void> deletar(Long id) {
        return pessoaRepository.deleteById(id)
            .then(auditoriaService.registrar("pessoa.deletada", id));
    }
}
```

### 6.4 Comparativo: JPA vs R2DBC

| Aspecto | JPA (perfil padrão) | R2DBC (perfil `r2dbc`) |
|---|---|---|
| Mecanismo de propagação | `ThreadLocal` | `SubscriberContext` do Reactor |
| Gerenciador de transações | `JpaTransactionManager` | `R2dbcTransactionManager` |
| Anotação declarativa | `@Transactional` | `@Transactional` (mesmo) |
| API programática | `TransactionTemplate` | `TransactionalOperator` + `.as(tx::transactional)` |
| Trocar de thread (`subscribeOn`) | Seguro | **Proibido** — perde o contexto transacional |
| `NESTED` (savepoints) | Suportado | **Não suportado** |
| Chamadas bloqueantes | `fromCallable` + `boundedElastic` | Desnecessário — tudo é não-bloqueante |
| Suporte native image | Completo | Completo |

---

## 7. Tratamento de Erros no Pipeline Reativo

Toda aplicação precisa converter exceções em respostas HTTP coerentes. Em WebFlux há dois níveis: operadores no pipeline (por operação) e um handler global (por toda a aplicação).

### 7.1 Operadores de Erro no Pipeline

Use os operadores abaixo dentro dos serviços e controllers para tratamento local:

**Kotlin**:
```kotlin
// onErrorMap: transforma o tipo da exceção (ex: DataAccessException → exceção de domínio)
fun buscarPorId(id: Long): Mono<PessoaResponseDTO> =
    pessoaRepository.findById(id)
        .switchIfEmpty(Mono.error(RecursoNaoEncontradoException("Pessoa $id não encontrada")))
        .onErrorMap(DataAccessException::class.java) { ex ->
            RegraNegocioException("Banco indisponível: ${ex.message}")
        }

// onErrorResume: recupera com lógica de fallback (ex: cache, valor padrão)
fun buscarComFallback(id: Long): Mono<PessoaResponseDTO> =
    pessoaRepository.findById(id)
        .onErrorResume(DataAccessException::class.java) { ex ->
            log.warn("Falha no banco, usando cache: ${ex.message}")
            cacheService.buscarPorId(id)
        }

// onErrorReturn: retorna valor padrão sem propagar o erro
fun buscarOuVazio(id: Long): Mono<PessoaResponseDTO> =
    pessoaRepository.findById(id)
        .onErrorReturn(PessoaResponseDTO.empty())

// doOnError: efeito colateral para logging — não altera o erro, apenas o observa
fun buscarComLog(id: Long): Mono<PessoaResponseDTO> =
    pessoaRepository.findById(id)
        .doOnError { ex -> log.error("Erro ao buscar pessoa {}: {}", id, ex.message) }
```

**Java**:
```java
// onErrorMap
public Mono<PessoaResponseDTO> buscarPorId(Long id) {
    return pessoaRepository.findById(id)
        .switchIfEmpty(Mono.error(new RecursoNaoEncontradoException("Pessoa " + id + " não encontrada")))
        .onErrorMap(DataAccessException.class, ex ->
            new RegraNegocioException("Banco indisponível: " + ex.getMessage()));
}

// onErrorResume
public Mono<PessoaResponseDTO> buscarComFallback(Long id) {
    return pessoaRepository.findById(id)
        .onErrorResume(DataAccessException.class, ex -> {
            log.warn("Falha no banco, usando cache: {}", ex.getMessage());
            return cacheService.buscarPorId(id);
        });
}

// onErrorReturn
public Mono<PessoaResponseDTO> buscarOuVazio(Long id) {
    return pessoaRepository.findById(id)
        .onErrorReturn(PessoaResponseDTO.empty());
}
```

### 7.2 Handler Global com `@RestControllerAdvice`

Centraliza o mapeamento de exceções para respostas HTTP RFC 7807 (`ProblemDetail`). O handler é reativo — pode retornar `Mono<ResponseEntity<ProblemDetail>>`.

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.exception

import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.bind.support.WebExchangeBindException
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(RecursoNaoEncontradoException::class)
    fun handleNotFound(ex: RecursoNaoEncontradoException): Mono<ResponseEntity<ProblemDetail>> {
        val problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.message ?: "Recurso não encontrado")
        problem.title = "Recurso Não Encontrado"
        return Mono.just(ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem))
    }

    @ExceptionHandler(RegraNegocioException::class)
    fun handleBusiness(ex: RegraNegocioException): Mono<ResponseEntity<ProblemDetail>> {
        val problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.message ?: "Regra violada")
        problem.title = "Erro de Negócio"
        return Mono.just(ResponseEntity.unprocessableEntity().body(problem))
    }

    // WebExchangeBindException é lançada quando @Valid falha no @RequestBody
    @ExceptionHandler(WebExchangeBindException::class)
    fun handleValidation(ex: WebExchangeBindException): Mono<ResponseEntity<ProblemDetail>> {
        val problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST)
        problem.title = "Erro de Validação"
        problem.setProperty("erros", ex.bindingResult.fieldErrors.map {
            mapOf("campo" to it.field, "mensagem" to (it.defaultMessage ?: "inválido"))
        })
        return Mono.just(ResponseEntity.badRequest().body(problem))
    }

    @ExceptionHandler(Exception::class)
    fun handleGeneric(ex: Exception, exchange: ServerWebExchange): Mono<ResponseEntity<ProblemDetail>> {
        val problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Erro inesperado")
        problem.title = "Erro Interno"
        return Mono.just(ResponseEntity.internalServerError().body(problem))
    }
}
```

**Java**:
```java
package br.webmobi.dadospessoais.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import reactor.core.publisher.Mono;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleNotFound(RecursoNaoEncontradoException ex) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Recurso Não Encontrado");
        return Mono.just(ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem));
    }

    @ExceptionHandler(RegraNegocioException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleBusiness(RegraNegocioException ex) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Erro de Negócio");
        return Mono.just(ResponseEntity.unprocessableEntity().body(problem));
    }

    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleValidation(WebExchangeBindException ex) {
        var problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setTitle("Erro de Validação");
        problem.setProperty("erros", ex.getBindingResult().getFieldErrors().stream()
            .map(fe -> Map.of(
                "campo", fe.getField(),
                "mensagem", fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "inválido"
            ))
            .toList());
        return Mono.just(ResponseEntity.badRequest().body(problem));
    }

    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<ProblemDetail>> handleGeneric(Exception ex) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Erro inesperado");
        problem.setTitle("Erro Interno");
        return Mono.just(ResponseEntity.internalServerError().body(problem));
    }
}
```

> **Native image**: `ProblemDetail` e `@RestControllerAdvice` são detectados automaticamente pelo processamento AOT — nenhum hint adicional é necessário.

---

## 8. Validação com Bean Validation

`@Valid` em `@RequestBody` aciona o Hibernate Validator antes de chamar o método do controller. A falha lança `WebExchangeBindException`, tratada pelo handler global (seção 7.2).

### 8.1 DTOs com Anotações de Validação

**Kotlin** (data class — use `@field:` para que as anotações atinjam o campo gerado):
```kotlin
package br.webmobi.dadospessoais.dto

import jakarta.validation.constraints.*
import java.time.LocalDate

data class PessoaRequestDTO(

    @field:NotBlank(message = "Username é obrigatório")
    @field:Size(min = 3, max = 50, message = "Username deve ter entre 3 e 50 caracteres")
    @field:Pattern(regexp = "^[a-zA-Z0-9_]+$", message = "Username deve conter apenas letras, números e _")
    val username: String,

    @field:NotBlank(message = "Nome completo é obrigatório")
    @field:Size(max = 200)
    val nomeCompleto: String,

    @field:Email(message = "E-mail inválido")
    @field:NotBlank(message = "E-mail é obrigatório")
    val email: String,

    @field:Past(message = "Data de nascimento deve ser no passado")
    val dataNascimento: LocalDate?,

    @field:NotBlank(message = "Senha é obrigatória")
    @field:Size(min = 8, message = "Senha deve ter no mínimo 8 caracteres")
    val senha: String
)
```

**Java** (record — anotações vão direto nos componentes, sem prefixo `@field:`):
```java
package br.webmobi.dadospessoais.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record PessoaRequestDTO(

    @NotBlank(message = "Username é obrigatório")
    @Size(min = 3, max = 50, message = "Username deve ter entre 3 e 50 caracteres")
    @Pattern(regexp = "^[a-zA-Z0-9_]+$", message = "Username deve conter apenas letras, números e _")
    String username,

    @NotBlank(message = "Nome completo é obrigatório")
    @Size(max = 200)
    String nomeCompleto,

    @Email(message = "E-mail inválido")
    @NotBlank(message = "E-mail é obrigatório")
    String email,

    @Past(message = "Data de nascimento deve ser no passado")
    LocalDate dataNascimento,

    @NotBlank(message = "Senha é obrigatória")
    @Size(min = 8, message = "Senha deve ter no mínimo 8 caracteres")
    String senha
) {}
```

### 8.2 Controller com `@Valid`

**Kotlin**:
```kotlin
@RestController
@RequestMapping("/pessoas")
class PessoaController(private val pessoaService: PessoaService) {

    // @Valid aciona Bean Validation; falha lança WebExchangeBindException (tratada no GlobalExceptionHandler)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun criar(@Valid @RequestBody dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
        pessoaService.criar(dto)

    @PutMapping("/{id}")
    fun atualizar(
        @PathVariable id: Long,
        @Valid @RequestBody dto: PessoaRequestDTO
    ): Mono<PessoaResponseDTO> =
        pessoaService.atualizar(id, dto)
}
```

**Java**:
```java
@RestController
@RequestMapping("/pessoas")
public class PessoaController {

    private final PessoaService pessoaService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<PessoaResponseDTO> criar(@Valid @RequestBody PessoaRequestDTO dto) {
        return pessoaService.criar(dto);
    }

    @PutMapping("/{id}")
    public Mono<PessoaResponseDTO> atualizar(
            @PathVariable Long id,
            @Valid @RequestBody PessoaRequestDTO dto) {
        return pessoaService.atualizar(id, dto);
    }
}
```

> **Native image**: Hibernate Validator tem suporte completo desde Spring Boot 3 — nenhum hint adicional para anotações padrão (`@NotBlank`, `@Email`, `@Size`, etc.). Validações com expressões regulares complexas em `@Pattern` podem precisar de `hints.resources().registerPattern("org/hibernate/validator/...")`.

---

## 9. Testes

### 9.1 `WebTestClient` — Testes de Controller (Integração)

`WebTestClient` é o cliente HTTP reativo para testes. Com `@SpringBootTest` sobe o contexto completo; com `bindToRouterFunction` ou `bindToController` sobe apenas a camada web.

**Dependências** (já incluídas em `spring-boot-starter-test`):
```kotlin
// Kotlin — nenhuma dependência extra necessária
testImplementation("org.springframework.boot:spring-boot-starter-test")
// inclui spring-test, WebTestClient, AssertJ, Mockk (se adicionado)
```

```xml
<!-- Java — nenhuma dependência extra necessária -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-test</artifactId>
    <scope>test</scope>
</dependency>
```

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.controller

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.expectBody
import java.time.LocalDate

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PessoaControllerTest(@Autowired val webTestClient: WebTestClient) {

    @Test
    fun `deve criar pessoa e retornar 201`() {
        val dto = PessoaRequestDTO(
            username = "joaosilva",
            nomeCompleto = "João Silva",
            email = "joao@example.com",
            dataNascimento = LocalDate.of(1990, 5, 15),
            senha = "senha_segura_123"
        )

        webTestClient.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(dto)
            .exchange()
            .expectStatus().isCreated
            .expectBody<PessoaResponseDTO>()
            .value { response ->
                assert(response.username == "joaosilva")
                assert(response.email == "joao@example.com")
            }
    }

    @Test
    fun `deve retornar 404 para pessoa inexistente`() {
        webTestClient.get().uri("/pessoas/999999")
            .exchange()
            .expectStatus().isNotFound
            .expectBody<ProblemDetail>()
            .value { problem ->
                assert(problem.title == "Recurso Não Encontrado")
            }
    }

    @Test
    fun `deve retornar 400 para dados inválidos`() {
        val dtoInvalido = mapOf("username" to "", "email" to "nao-e-email")

        webTestClient.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(dtoInvalido)
            .exchange()
            .expectStatus().isBadRequest
            .expectBody<ProblemDetail>()
            .value { problem ->
                assert(problem.title == "Erro de Validação")
            }
    }

    @Test
    fun `deve listar todas as pessoas`() {
        webTestClient.get().uri("/pessoas")
            .exchange()
            .expectStatus().isOk
            .expectBodyList(PessoaResponseDTO::class.java)
            .hasSize(0)  // banco começa vazio a cada teste
    }

    @Test
    fun `deve retornar stream de SSE`() {
        webTestClient.get().uri("/pessoas/stream")
            .accept(MediaType.TEXT_EVENT_STREAM)
            .exchange()
            .expectStatus().isOk
            .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
    }
}
```

**Java**:
```java
package br.webmobi.dadospessoais.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.test.web.reactive.server.WebTestClient;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class PessoaControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    public void deveCriarPessoaERetornar201() {
        var dto = new PessoaRequestDTO("joaosilva", "João Silva",
            "joao@example.com", LocalDate.of(1990, 5, 15), "senha_segura_123");

        webTestClient.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(dto)
            .exchange()
            .expectStatus().isCreated()
            .expectBody(PessoaResponseDTO.class)
            .value(response -> {
                assertThat(response.username()).isEqualTo("joaosilva");
                assertThat(response.email()).isEqualTo("joao@example.com");
            });
    }

    @Test
    public void deveRetornar404ParaPessoaInexistente() {
        webTestClient.get().uri("/pessoas/999999")
            .exchange()
            .expectStatus().isNotFound()
            .expectBody(ProblemDetail.class)
            .value(problem ->
                assertThat(problem.getTitle()).isEqualTo("Recurso Não Encontrado")
            );
    }

    @Test
    public void deveRetornar400ParaDadosInvalidos() {
        var dtoInvalido = Map.of("username", "", "email", "nao-e-email");

        webTestClient.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(dtoInvalido)
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody(ProblemDetail.class)
            .value(problem ->
                assertThat(problem.getTitle()).isEqualTo("Erro de Validação")
            );
    }
}
```

### 9.2 `@DataR2dbcTest` — Testes de Repositório (Slice)

Carrega apenas a camada R2DBC: repositórios, entidades e conversores. Não sobe controllers, services nem security — muito mais rápido que `@SpringBootTest`.

**Kotlin**:
```kotlin
package br.webmobi.dadospessoais.repository

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.data.r2dbc.DataR2dbcTest
import reactor.test.StepVerifier
import java.time.LocalDate

@DataR2dbcTest
class PessoaR2dbcRepositoryTest(@Autowired val repository: PessoaR2dbcRepository) {

    @Test
    fun `deve salvar e recuperar pessoa por id`() {
        val pessoa = Pessoa(
            username = "testuser",
            nomeCompleto = "Test User",
            email = "test@example.com",
            dataNascimento = LocalDate.of(1990, 1, 1),
            telefone = null,
            senha = "hashed_password"
        )

        StepVerifier.create(
            repository.save(pessoa)
                .flatMap { salva -> repository.findById(salva.id!!) }
        )
        .expectNextMatches { p ->
            p.username == "testuser" && p.email == "test@example.com"
        }
        .verifyComplete()
    }

    @Test
    fun `deve retornar Mono vazio para id inexistente`() {
        StepVerifier.create(repository.findById(999L))
            .verifyComplete()  // Mono vazio: nenhum elemento, nenhum erro
    }

    @Test
    fun `deve deletar pessoa por id`() {
        val pessoa = Pessoa(username = "paraDeletar", nomeCompleto = "Del User",
            email = "del@example.com", dataNascimento = null, telefone = null,
            senha = "pwd")

        StepVerifier.create(
            repository.save(pessoa)
                .flatMap { salva -> repository.deleteById(salva.id!!).thenReturn(salva.id!!) }
                .flatMap { id -> repository.findById(id) }
        )
        .verifyComplete()  // Mono vazio após deletar confirma remoção
    }

    @Test
    fun `deve listar todas as pessoas como Flux`() {
        val pessoas = listOf(
            Pessoa(username = "user1", nomeCompleto = "User 1", email = "u1@example.com",
                dataNascimento = null, telefone = null, senha = "pwd1"),
            Pessoa(username = "user2", nomeCompleto = "User 2", email = "u2@example.com",
                dataNascimento = null, telefone = null, senha = "pwd2")
        )

        StepVerifier.create(
            repository.saveAll(pessoas).collectList()
                .flatMapMany { repository.findAll() }
        )
        .expectNextCount(2)
        .verifyComplete()
    }
}
```

**Java**:
```java
package br.webmobi.dadospessoais.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.r2dbc.DataR2dbcTest;
import reactor.test.StepVerifier;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataR2dbcTest
public class PessoaR2dbcRepositoryTest {

    @Autowired
    private PessoaR2dbcRepository repository;

    @Test
    public void deveSalvarERecuperarPessoa() {
        var pessoa = new Pessoa(null, "testuser", "Test User",
            LocalDate.of(1990, 1, 1), "test@example.com", null, "hashed_password");

        StepVerifier.create(
            repository.save(pessoa)
                .flatMap(salva -> repository.findById(salva.getId()))
        )
        .expectNextMatches(p ->
            "testuser".equals(p.getUsername()) && "test@example.com".equals(p.getEmail())
        )
        .verifyComplete();
    }

    @Test
    public void deveRetornarMonoVazioParaIdInexistente() {
        StepVerifier.create(repository.findById(999L))
            .verifyComplete();
    }

    @Test
    public void deveDeletarPessoaPorId() {
        var pessoa = new Pessoa(null, "paraDeletar", "Del User",
            null, "del@example.com", null, "pwd");

        StepVerifier.create(
            repository.save(pessoa)
                .flatMap(salva -> repository.deleteById(salva.getId()).thenReturn(salva.getId()))
                .flatMap(id -> repository.findById(id))
        )
        .verifyComplete();
    }
}
```

### 9.3 `StepVerifier` — Padrões para Testes de Serviço

`StepVerifier` é usado em testes unitários de serviços (com mocks) e em `@DataR2dbcTest`. Padrões mais comuns:

**Kotlin**:
```kotlin
// Verificar elemento e completar
StepVerifier.create(pessoaService.buscarPorId(1L))
    .expectNextMatches { it.username == "joao" }
    .verifyComplete()

// Verificar múltiplos elementos em ordem
StepVerifier.create(pessoaService.listarTodos())
    .expectNextCount(3)
    .verifyComplete()

// Verificar que emite erro do tipo esperado
StepVerifier.create(pessoaService.buscarPorId(999L))
    .expectError(RecursoNaoEncontradoException::class.java)
    .verify()

// Verificar erro com mensagem específica
StepVerifier.create(pessoaService.buscarPorId(999L))
    .expectErrorMatches { ex ->
        ex is RecursoNaoEncontradoException && ex.message!!.contains("999")
    }
    .verify()

// Testar com tempo virtual (ex: retry com delay, timeout)
StepVerifier.withVirtualTime { pessoaService.buscarComRetry(1L) }
    .thenAwait(Duration.ofSeconds(5))
    .expectNextCount(1)
    .verifyComplete()
```

**Java**:
```java
// Verificar elemento e completar
StepVerifier.create(pessoaService.buscarPorId(1L))
    .expectNextMatches(p -> "joao".equals(p.username()))
    .verifyComplete();

// Verificar erro
StepVerifier.create(pessoaService.buscarPorId(999L))
    .expectError(RecursoNaoEncontradoException.class)
    .verify();

// Verificar erro com mensagem
StepVerifier.create(pessoaService.buscarPorId(999L))
    .expectErrorMatches(ex ->
        ex instanceof RecursoNaoEncontradoException &&
        ex.getMessage().contains("999")
    )
    .verify();

// Tempo virtual
StepVerifier.withVirtualTime(() -> pessoaService.buscarComRetry(1L))
    .thenAwait(Duration.ofSeconds(5))
    .expectNextCount(1)
    .verifyComplete();
```

> **Native image com testes**: `@DataR2dbcTest` roda na JVM. Para testar o binário nativo compilado, use `@NativeTest` — ele executa os testes contra o executável nativo e detecta erros de reflexão que testes JVM não pegam.

---

## 10. Migração de Banco com Flyway e R2DBC

Flyway é uma ferramenta bloqueante (JDBC). Com R2DBC, a estratégia é: **Flyway roda via JDBC somente no startup** (antes do contexto reativo estar ativo), e o runtime usa R2DBC normalmente.

Spring Boot auto-configura isso quando `flyway-core` e um driver JDBC estão no classpath junto com R2DBC.

### 10.1 Dependências

**Kotlin** (`build.gradle.kts`):
```kotlin
dependencies {
    // Runtime reativo (já existe no projeto)
    implementation("org.springframework.boot:spring-boot-starter-data-r2dbc")
    runtimeOnly("io.r2dbc:r2dbc-h2")

    // Flyway — executa via JDBC apenas no startup
    implementation("org.flywaydb:flyway-core")
    runtimeOnly("com.h2database:h2")        // driver JDBC do H2 para o Flyway

    // Para outros bancos em produção, adicionar o driver JDBC equivalente:
    // runtimeOnly("org.postgresql:postgresql")          // PostgreSQL JDBC
    // runtimeOnly("io.r2dbc:r2dbc-postgresql")          // PostgreSQL R2DBC
}
```

**Java** (`pom.xml`):
```xml
<!-- Flyway -->
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>

<!-- Driver JDBC para Flyway (H2 em dev; em prod use o driver do banco escolhido) -->
<dependency>
    <groupId>com.h2database</groupId>
    <artifactId>h2</artifactId>
    <scope>runtime</scope>
</dependency>
```

### 10.2 Configuração

Spring Boot configura o Flyway automaticamente usando `spring.datasource.*` para JDBC e `spring.r2dbc.*` para o runtime reativo. Não é necessário criar nenhum `@Bean` adicional.

**`application.properties`**:
```properties
# R2DBC — driver reativo usado em runtime
spring.r2dbc.url=r2dbc:h2:mem:///dadospessoaisdb;DB_CLOSE_DELAY=-1
spring.r2dbc.username=sa
spring.r2dbc.password=

# JDBC — usado apenas pelo Flyway no startup; mesmo banco, driver diferente
spring.datasource.url=jdbc:h2:mem:dadospessoaisdb;DB_CLOSE_DELAY=-1
spring.datasource.username=sa
spring.datasource.password=
spring.datasource.driver-class-name=org.h2.Driver

# Flyway
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration

# Desabilitar inicialização SQL automática do Spring — Flyway assume o controle
spring.sql.init.mode=never
```

**`application-r2dbc.properties`** (sobrescreve o default quando o perfil r2dbc está ativo):
```properties
# Herda as configurações acima — sem alterações necessárias para H2 em memória
```

> **Importante**: desabilite `spring.jpa.hibernate.ddl-auto` (ou remova a propriedade) quando usar Flyway — o schema deve ser gerenciado exclusivamente pelas migrations.

### 10.3 Scripts de Migração

Criar em `src/main/resources/db/migration/`. O Flyway executa os scripts em ordem de versão no startup.

```
src/main/resources/db/migration/
├── V1__init_schema.sql
└── V2__seed_conhecimentos.sql
```

**`V1__init_schema.sql`**:
```sql
CREATE TABLE pessoa (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    username   VARCHAR(50)  NOT NULL UNIQUE,
    nome_completo VARCHAR(200) NOT NULL,
    data_nascimento DATE,
    email      VARCHAR(200) NOT NULL UNIQUE,
    telefone   VARCHAR(20),
    senha      VARCHAR(200) NOT NULL
);

CREATE TABLE conhecimento (
    id   BIGINT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(100) NOT NULL UNIQUE
);

CREATE TABLE pessoa_conhecimento (
    pessoa_id       BIGINT NOT NULL REFERENCES pessoa(id) ON DELETE CASCADE,
    conhecimento_id BIGINT NOT NULL REFERENCES conhecimento(id) ON DELETE CASCADE,
    PRIMARY KEY (pessoa_id, conhecimento_id)
);
```

**`V2__seed_conhecimentos.sql`**:
```sql
INSERT INTO conhecimento (nome) VALUES
    ('Java'),
    ('Kotlin'),
    ('Spring Boot'),
    ('React'),
    ('PostgreSQL');
```

### 10.4 GraalVM Native Image com Flyway

Flyway 10.x tem suporte nativo de primeira classe — Spring Boot registra os hints automaticamente via `FlywaAutoConfiguration`. Nenhuma configuração adicional é necessária para migrations SQL padrão.

Se usar callbacks Java customizados (`FlywayCallback`), registrar a classe:

**Kotlin**:
```kotlin
// No NativeHints.kt, apenas se houver callbacks Java customizados
hints.reflection()
    .registerType(MeuFlywayCallback::class.java,
        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
        MemberCategory.INVOKE_PUBLIC_METHODS)
```

**Java**:
```java
// No NativeHints.java, apenas se houver callbacks Java customizados
hints.reflection().registerType(MeuFlywayCallback.class,
    MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
    MemberCategory.INVOKE_PUBLIC_METHODS);
```

---

## Referência: Tópicos para Exploração Futura

Lista organizada de tópicos relevantes para o desenvolvimento de aplicações WebFlux + R2DBC + GraalVM Native, além do que já está implementado no projeto e nos exemplos acima.

### Padrões Reativos Avançados

| Tópico | Descrição resumida |
|---|---|
| Retry com backoff exponencial | `retryWhen(Retry.backoff(n, Duration))` para chamadas a serviços externos instáveis |
| Timeout por operação | `.timeout(Duration)` e `.timeoutReturn(Duration, fallback)` para delimitar SLAs |
| Backpressure | `onBackpressureBuffer`, `onBackpressureDrop`, `limitRate(n)` para `Flux` de alto volume |
| Cache de resultados reativos | `Mono.cache()`, `Flux.cache()` e `CacheMono`/`CacheFlux` do `reactor-extra` |

### R2DBC — Funcionalidades Avançadas

| Tópico | Descrição resumida |
|---|---|
| Consultas com `@Query` | SQL nativo e parâmetros nomeados em repositórios R2DBC |
| `DatabaseClient` | API de baixo nível para SQL dinâmico, batch inserts e `RETURNING` |
| Paginação reativa | `Pageable` com R2DBC; limitações vs JPA (sem `Page<T>`, apenas `Flux` + `count`) |
| Conversores customizados | `@ReadingConverter`/`@WritingConverter` para tipos não suportados (`enum`, JSON, UUID) |
| R2DBC Connection Pool | Configuração de `initialSize`, `maxSize`, `maxIdleTime`, `validationQuery` |

### Streaming e Tempo Real

| Tópico | Descrição resumida |
|---|---|
| Server-Sent Events (SSE) | Retornar `Flux<T>` com `produces = TEXT_EVENT_STREAM_VALUE`; zero hints extras |
| WebSocket reativo | `WebSocketHandler` + `WebSocketSession` para canais bidirecionais |

### Resiliência

| Tópico | Descrição resumida |
|---|---|
| Circuit breaker reativo | Resilience4j com `ReactorCircuitBreaker`; `transformDeferred` no pipeline |
| Rate limiter | `RateLimiter` do Resilience4j com operadores reativos |
| Bulkhead | Limita concorrência com `Bulkhead` semafórico do Resilience4j |

### Observabilidade

| Tópico | Descrição resumida |
|---|---|
| Métricas com Micrometer | `Flux.metrics()` / `Mono.metrics()` com nomeação de sinais; export para Prometheus |
| Distributed tracing | Micrometer Tracing com Brave/OpenTelemetry; propagação de `traceId` pelo `SubscriberContext` |
| Actuator em WebFlux | Endpoints reativos; grupos de probes (`readiness`, `liveness`) para Kubernetes |

### Segurança Avançada

| Tópico | Descrição resumida |
|---|---|
| CORS em WebFlux | `CorsWebFilter` global ou `@CrossOrigin` por controller; diferente do MVC |
| Rate limiting por IP/usuário | Filtro reativo com Bucket4j ou custom `WebFilter` |

### Build e Deploy Native Avançado

| Tópico | Descrição resumida |
|---|---|
| `@ImportRuntimeHints` | Forma moderna de registrar hints por classe; substitui `RuntimeHintsRegistrar` global |
| Teste de hints com predicados | `RuntimeHintsPredicates` + `assertThat` para verificar hints antes do build nativo |
| `@NativeTest` | Executa testes contra o binário nativo compilado; detecta falhas de reflexão que JVM não pega |
| Buildpacks vs Dockerfile nativo | `bootBuildImage` sem GraalVM local vs Dockerfile com `native-image`; trade-off de velocidade |
| Profile de memória native | `-Xmx` fixo; configuração de heap e metaspace para containers com limite de memória |

---

## Resumo de Compatibilidade

| Funcionalidade | WebFlux | Native Image | Dificuldade de Hints |
|---|---|---|---|
| JMS (ActiveMQ Artemis) | Via bridge `Sinks` | Parcial — hints manuais | Média |
| Kafka (`reactor-kafka`) | Nativo | Boa | Baixa |
| `@Scheduled` + Reactor | `subscribe()` interno | Completa | Nenhuma |
| `Mono.zip` / paralelo | Nativo | Completa | Nenhuma |
| `WebClient` direto | Nativo | Completa | Nenhuma |
| `@HttpExchange` | Nativo | Boa — 1 hint por interface | Baixa |
| gRPC + `reactor-grpc` | Nativo | Parcial — muitos hints | Alta |
| JWT (Nimbus via Spring) | Nativo | Completa (hints built-in) | Nenhuma |
| `@PreAuthorize` Reactive | `@EnableReactiveMethodSecurity` | Completa | Nenhuma |
| `@Transactional` R2DBC | Via `R2dbcTransactionManager` | Completa | Nenhuma |
| `TransactionalOperator` | `.as(tx::transactional)` | Completa | Nenhuma |
| Tratamento de erros reativo | `onErrorMap`/`Resume`/`Return` | Completa | Nenhuma |
| `@RestControllerAdvice` + `ProblemDetail` | Nativo | Completa | Nenhuma |
| Bean Validation (`@Valid`) | `WebExchangeBindException` | Completa | Nenhuma |
| `WebTestClient` | Testes de integração | N/A (teste JVM) | — |
| `@DataR2dbcTest` | Slice test de repositório | N/A (teste JVM) | — |
| Flyway + R2DBC | JDBC no startup, R2DBC no runtime | Completa | Nenhuma |
