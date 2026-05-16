package br.webmobi.dadospessoais.integration;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
abstract class AbstractPessoaControllerTest {

    @Autowired
    WebTestClient client;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final AtomicLong createdId = new AtomicLong();

    private Map<String, Object> validRequest() {
        return Map.of(
            "username", "user_" + suffix,
            "nomeCompleto", "Fulano Teste",
            "dataNascimento", LocalDate.of(1990, 5, 15).toString(),
            "email", "fulano_" + suffix + "@test.com",
            "senha", "senha123",
            "conhecimentoIds", List.of(1)
        );
    }

    @Test
    @Order(1)
    void listarConhecimentos_retorna200ComLista() {
        client.get().uri("/conhecimentos")
            .exchange()
            .expectStatus().isOk()
            .expectBodyList(Map.class).hasSize(5);
    }

    @Test
    @Order(2)
    void criarPessoa_dadosValidos_retorna201() {
        var body = client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(validRequest())
            .exchange()
            .expectStatus().isCreated()
            .expectBody(Map.class)
            .returnResult().getResponseBody();

        assertThat(body).isNotNull();
        assertThat(body.get("username")).isEqualTo("user_" + suffix);
        createdId.set(((Number) body.get("id")).longValue());
    }

    @Test
    @Order(3)
    void criarPessoa_usernameRepetido_retorna409() {
        // Garante que a pessoa existe primeiro
        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(validRequest())
            .exchange();

        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(validRequest())
            .exchange()
            .expectStatus().isEqualTo(409);
    }

    @Test
    @Order(4)
    void criarPessoa_dataNascimentoFutura_retorna422() {
        var req = new java.util.HashMap<>(validRequest());
        req.put("username", "futuro_" + suffix);
        req.put("email", "futuro_" + suffix + "@test.com");
        req.put("dataNascimento", LocalDate.now().plusDays(1).toString());

        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(req)
            .exchange()
            .expectStatus().isEqualTo(422);
    }

    @Test
    @Order(5)
    void criarPessoa_conhecimentoInexistente_retorna422() {
        var req = new java.util.HashMap<>(validRequest());
        req.put("username", "novo_" + suffix);
        req.put("email", "novo_" + suffix + "@test.com");
        req.put("conhecimentoIds", List.of(9999));

        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(req)
            .exchange()
            .expectStatus().isEqualTo(422);
    }

    @Test
    @Order(6)
    void listarPessoas_retorna200() {
        client.get().uri("/pessoas")
            .exchange()
            .expectStatus().isOk();
    }

    @Test
    @Order(7)
    void buscarPessoaPorId_existe_retorna200() {
        // Cria a pessoa e obtém o ID
        var body = client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of(
                "username", "find_" + suffix,
                "nomeCompleto", "Find Me",
                "dataNascimento", "1990-01-01",
                "email", "find_" + suffix + "@test.com",
                "senha", "s",
                "conhecimentoIds", List.of(1)
            ))
            .exchange()
            .expectBody(Map.class).returnResult().getResponseBody();

        long id = ((Number) body.get("id")).longValue();

        client.get().uri("/pessoas/" + id)
            .exchange()
            .expectStatus().isOk()
            .expectBody(Map.class)
            .value(m -> assertThat(m.get("username")).isEqualTo("find_" + suffix));
    }

    @Test
    @Order(8)
    void buscarPessoaPorId_naoExiste_retorna404() {
        client.get().uri("/pessoas/999999")
            .exchange()
            .expectStatus().isNotFound();
    }

    @Test
    @Order(9)
    void atualizarPessoa_dadosValidos_retorna200() {
        var body = client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of(
                "username", "upd_" + suffix,
                "nomeCompleto", "To Update",
                "dataNascimento", "1990-01-01",
                "email", "upd_" + suffix + "@test.com",
                "senha", "s",
                "conhecimentoIds", List.of(1)
            ))
            .exchange()
            .expectBody(Map.class).returnResult().getResponseBody();

        long id = ((Number) body.get("id")).longValue();

        client.put().uri("/pessoas/" + id)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of(
                "nomeCompleto", "Updated Name",
                "dataNascimento", "1990-01-01",
                "email", "upd_" + suffix + "@test.com",
                "conhecimentoIds", List.of(2)
            ))
            .exchange()
            .expectStatus().isOk()
            .expectBody(Map.class)
            .value(m -> assertThat(m.get("nomeCompleto")).isEqualTo("Updated Name"));
    }

    @Test
    @Order(10)
    void deletarPessoa_existe_retorna204() {
        var body = client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of(
                "username", "del_" + suffix,
                "nomeCompleto", "To Delete",
                "dataNascimento", "1990-01-01",
                "email", "del_" + suffix + "@test.com",
                "senha", "s",
                "conhecimentoIds", List.of(1)
            ))
            .exchange()
            .expectBody(Map.class).returnResult().getResponseBody();

        long id = ((Number) body.get("id")).longValue();

        client.delete().uri("/pessoas/" + id)
            .exchange()
            .expectStatus().isNoContent();
    }

    @Test
    @Order(11)
    void deletarPessoa_naoExiste_retorna404() {
        client.delete().uri("/pessoas/999999")
            .exchange()
            .expectStatus().isNotFound();
    }
}
