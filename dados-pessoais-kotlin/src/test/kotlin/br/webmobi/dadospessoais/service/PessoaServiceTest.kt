package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.PessoaRequestDTO
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO
import br.webmobi.dadospessoais.entity.Conhecimento
import br.webmobi.dadospessoais.entity.Pessoa
import br.webmobi.dadospessoais.exception.ConflitoException
import br.webmobi.dadospessoais.exception.RecursoNaoEncontradoException
import br.webmobi.dadospessoais.exception.RegraNegocioException
import br.webmobi.dadospessoais.repository.ConhecimentoJpaRepository
import br.webmobi.dadospessoais.repository.PessoaJpaRepository
import io.mockk.every
import io.mockk.mockk
import jakarta.validation.Validation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.transaction.PlatformTransactionManager
import reactor.test.StepVerifier
import java.time.LocalDate
import java.util.Optional

class PessoaServiceTest {

    private lateinit var pessoaRepository: PessoaJpaRepository
    private lateinit var conhecimentoRepository: ConhecimentoJpaRepository
    private lateinit var transactionManager: PlatformTransactionManager
    private lateinit var service: PessoaService

    @BeforeEach
    fun setup() {
        pessoaRepository = mockk()
        conhecimentoRepository = mockk()
        // relaxed = true: commit/rollback são void — não precisam de stub explícito
        transactionManager = mockk(relaxed = true)
        service = PessoaServiceJpaImpl(pessoaRepository, conhecimentoRepository, transactionManager)
    }

    private fun requestDTO(
        username: String = "joao",
        nomeCompleto: String = "João Silva",
        dataNascimento: LocalDate = LocalDate.of(1990, 1, 1),
        email: String = "joao@example.com",
        telefone: String? = null,
        senha: String = "secret",
        conhecimentoIds: List<Long> = listOf(1L)
    ) = PessoaRequestDTO(username, nomeCompleto, dataNascimento, email, telefone, senha, conhecimentoIds)

    private fun updateDTO(
        nomeCompleto: String = "João Atualizado",
        dataNascimento: LocalDate = LocalDate.of(1990, 1, 1),
        email: String = "joao@example.com",
        telefone: String? = null,
        conhecimentoIds: List<Long> = listOf(1L)
    ) = PessoaUpdateDTO(nomeCompleto, dataNascimento, email, telefone, conhecimentoIds)

    @Test
    fun `criar lança ConflitoException quando username já existe`() {
        every { pessoaRepository.existsByUsername("joao") } returns true

        StepVerifier.create(service.criar(requestDTO()))
            .expectErrorMatches { it is ConflitoException && it.message!!.contains("joao") }
            .verify()
    }

    @Test
    fun `criar lança ConflitoException quando email já existe`() {
        every { pessoaRepository.existsByUsername("joao") } returns false
        every { pessoaRepository.existsByEmail("joao@example.com") } returns true

        StepVerifier.create(service.criar(requestDTO()))
            .expectErrorMatches { it is ConflitoException && it.message!!.contains("joao@example.com") }
            .verify()
    }

    @Test
    fun `criar lança RegraNegocioException quando conhecimento não existe`() {
        every { pessoaRepository.existsByUsername("joao") } returns false
        every { pessoaRepository.existsByEmail("joao@example.com") } returns false
        every { conhecimentoRepository.findById(1L) } returns Optional.empty()

        StepVerifier.create(service.criar(requestDTO()))
            .expectErrorMatches { it is RegraNegocioException && it.message!!.contains("id=1") }
            .verify()
    }

    @Test
    fun `criar salva pessoa com sucesso`() {
        val conhecimento = Conhecimento(id = 1L, nome = "Java")
        val pessoaSalva = Pessoa(
            id = 1L,
            username = "joao",
            nomeCompleto = "João Silva",
            dataNascimento = LocalDate.of(1990, 1, 1),
            email = "joao@example.com",
            senha = "secret",
            conhecimentos = mutableSetOf(conhecimento)
        )
        every { pessoaRepository.existsByUsername("joao") } returns false
        every { pessoaRepository.existsByEmail("joao@example.com") } returns false
        every { conhecimentoRepository.findById(1L) } returns Optional.of(conhecimento)
        every { pessoaRepository.save(any()) } returns pessoaSalva

        StepVerifier.create(service.criar(requestDTO()))
            .assertNext { dto ->
                assertThat(dto.username).isEqualTo("joao")
                assertThat(dto.email).isEqualTo("joao@example.com")
                assertThat(dto.conhecimentos).hasSize(1)
            }
            .verifyComplete()
    }

    @Test
    fun `buscarPorId lança RecursoNaoEncontradoException quando pessoa não existe`() {
        every { pessoaRepository.findById(99L) } returns Optional.empty()

        StepVerifier.create(service.buscarPorId(99L))
            .expectErrorMatches { it is RecursoNaoEncontradoException && it.message!!.contains("id=99") }
            .verify()
    }

    @Test
    fun `atualizar lança RecursoNaoEncontradoException quando pessoa não existe`() {
        every { pessoaRepository.findById(99L) } returns Optional.empty()

        StepVerifier.create(service.atualizar(99L, updateDTO()))
            .expectErrorMatches { it is RecursoNaoEncontradoException && it.message!!.contains("id=99") }
            .verify()
    }

    @Test
    fun `atualizar lança ConflitoException quando email já está em uso por outra pessoa`() {
        val pessoa = Pessoa(
            id = 1L, username = "joao", nomeCompleto = "João Silva",
            dataNascimento = LocalDate.of(1990, 1, 1), email = "joao@example.com", senha = "secret"
        )
        every { pessoaRepository.findById(1L) } returns Optional.of(pessoa)
        every { pessoaRepository.existsByEmailAndIdNot("novo@example.com", 1L) } returns true

        StepVerifier.create(service.atualizar(1L, updateDTO(email = "novo@example.com")))
            .expectErrorMatches { it is ConflitoException && it.message!!.contains("novo@example.com") }
            .verify()
    }

    @Test
    fun `deletar lança RecursoNaoEncontradoException quando pessoa não existe`() {
        every { pessoaRepository.findById(99L) } returns Optional.empty()

        StepVerifier.create(service.deletar(99L))
            .expectErrorMatches { it is RecursoNaoEncontradoException && it.message!!.contains("id=99") }
            .verify()
    }

    @Test
    fun `PessoaRequestDTO rejeita dataNascimento futura`() {
        val validator = Validation.buildDefaultValidatorFactory().validator
        val dto = requestDTO(dataNascimento = LocalDate.now().plusDays(1))

        val violations = validator.validate(dto)

        assertThat(violations).anyMatch { it.propertyPath.toString() == "dataNascimento" }
    }
}
