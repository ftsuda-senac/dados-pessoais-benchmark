package br.webmobi.dadospessoais.integration

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.expectBody
import java.util.UUID

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
abstract class AbstractPessoaControllerTest {

    @Autowired
    lateinit var client: WebTestClient

    // Único por instância: JUnit 5 cria uma nova instância por método de teste,
    // então cada teste tem usernames/emails distintos sem risco de conflito no banco.
    private val suffix = UUID.randomUUID().toString().take(8)

    private fun createRequest(
        n: Int = 1,
        conhecimentoIds: List<Long> = listOf(1L),
        overrides: Map<String, Any> = emptyMap()
    ): Map<String, Any> = mapOf(
        "username" to "user_${suffix}_$n",
        "nomeCompleto" to "Test User $n",
        "dataNascimento" to "1990-01-01",
        "email" to "user_${suffix}_$n@test.com",
        "senha" to "secret",
        "conhecimentoIds" to conhecimentoIds
    ) + overrides

    private fun postPessoa(n: Int = 1, conhecimentoIds: List<Long> = listOf(1L)): Long {
        val body = client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(createRequest(n, conhecimentoIds))
            .exchange()
            .expectStatus().isCreated
            .expectBody<Map<String, Any>>()
            .returnResult()
            .responseBody!!
        return (body["id"] as Number).toLong()
    }

    @Test
    fun `GET conhecimentos retorna lista com itens do seed`() {
        client.get().uri("/conhecimentos")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$").isArray
            .jsonPath("$[?(@.nome == 'Java')]").exists()
            .jsonPath("$[?(@.nome == 'Kotlin')]").exists()
            .jsonPath("$[?(@.nome == 'Spring Boot')]").exists()
    }

    @Test
    fun `POST pessoas cria com sucesso e retorna 201`() {
        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(createRequest(1, listOf(1L, 2L)))
            .exchange()
            .expectStatus().isCreated
            .expectBody()
            .jsonPath("$.id").isNumber
            .jsonPath("$.username").isEqualTo("user_${suffix}_1")
            .jsonPath("$.email").isEqualTo("user_${suffix}_1@test.com")
            .jsonPath("$.conhecimentos[?(@.nome == 'Java')]").exists()
            .jsonPath("$.conhecimentos[?(@.nome == 'Kotlin')]").exists()
    }

    @Test
    fun `GET pessoas por id retorna pessoa existente`() {
        val id = postPessoa(2)
        client.get().uri("/pessoas/$id")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.username").isEqualTo("user_${suffix}_2")
            .jsonPath("$.dataNascimento").isEqualTo("1990-01-01")
    }

    @Test
    fun `GET pessoas retorna lista contendo pessoa criada`() {
        postPessoa(3)
        client.get().uri("/pessoas")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$").isArray
            .jsonPath("$[?(@.username == 'user_${suffix}_3')]").exists()
    }

    @Test
    fun `PUT pessoas atualiza nome e troca conhecimentos`() {
        val id = postPessoa(4, listOf(1L))
        client.put().uri("/pessoas/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(mapOf(
                "nomeCompleto" to "Nome Atualizado",
                "dataNascimento" to "1990-01-01",
                "email" to "user_${suffix}_4@test.com",
                "conhecimentoIds" to listOf(2L)
            ))
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.nomeCompleto").isEqualTo("Nome Atualizado")
            .jsonPath("$.conhecimentos.length()").isEqualTo(1)
            .jsonPath("$.conhecimentos[?(@.nome == 'Kotlin')]").exists()
    }

    @Test
    fun `DELETE pessoas retorna 204 e recurso nao existe apos exclusao`() {
        val id = postPessoa(5)
        client.delete().uri("/pessoas/$id")
            .exchange()
            .expectStatus().isNoContent
        client.get().uri("/pessoas/$id")
            .exchange()
            .expectStatus().isNotFound
    }

    @Test
    fun `GET pessoas id inexistente retorna 404`() {
        client.get().uri("/pessoas/999999")
            .exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.status").isEqualTo(404)
            .jsonPath("$.title").isEqualTo("Recurso não encontrado")
    }

    @Test
    fun `POST pessoas username duplicado retorna 409`() {
        postPessoa(6)
        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(createRequest(6, overrides = mapOf("email" to "outro_${suffix}@test.com")))
            .exchange()
            .expectStatus().isEqualTo(409)
            .expectBody()
            .jsonPath("$.status").isEqualTo(409)
    }

    @Test
    fun `POST pessoas email duplicado retorna 409`() {
        postPessoa(7)
        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(createRequest(7, overrides = mapOf("username" to "outro_${suffix}")))
            .exchange()
            .expectStatus().isEqualTo(409)
    }

    @Test
    fun `POST pessoas com username em branco retorna 422`() {
        client.post().uri("/pessoas")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(createRequest(8, overrides = mapOf("username" to "")))
            .exchange()
            .expectStatus().isEqualTo(422)
            .expectBody()
            .jsonPath("$.status").isEqualTo(422)
    }

    @Test
    fun `PUT pessoas id inexistente retorna 404`() {
        client.put().uri("/pessoas/999999")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(mapOf(
                "nomeCompleto" to "Test",
                "dataNascimento" to "1990-01-01",
                "email" to "put_${suffix}@test.com",
                "conhecimentoIds" to listOf(1L)
            ))
            .exchange()
            .expectStatus().isNotFound
    }
}
