package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO
import br.webmobi.dadospessoais.dto.PessoaRequestDTO
import br.webmobi.dadospessoais.dto.PessoaResponseDTO
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO
import br.webmobi.dadospessoais.entity.Pessoa
import br.webmobi.dadospessoais.exception.ConflitoException
import br.webmobi.dadospessoais.exception.RecursoNaoEncontradoException
import br.webmobi.dadospessoais.exception.RegraNegocioException
import br.webmobi.dadospessoais.repository.ConhecimentoJpaRepository
import br.webmobi.dadospessoais.repository.PessoaJpaRepository
import jakarta.validation.Valid
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.validation.annotation.Validated
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

// @Validated cria proxy CGLIB que intercepta @Valid antes do corpo do método.
// A validação ocorre sincronamente no thread do caller, antes do Mono ser construído,
// o que é compatível com WebFlux. ConstraintViolationException é tratada no GlobalExceptionHandler.
@Service
@Profile("!r2dbc")
@Validated
class PessoaServiceJpaImpl(
    private val pessoaRepository: PessoaJpaRepository,
    private val conhecimentoRepository: ConhecimentoJpaRepository,
    transactionManager: PlatformTransactionManager
) : PessoaService {

    private val transactionTemplate = TransactionTemplate(transactionManager)

    override fun criar(@Valid dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
        Mono.fromCallable {
            transactionTemplate.execute {
                if (pessoaRepository.existsByUsername(dto.username.trim())) {
                    throw ConflitoException("username '${dto.username}' já está em uso")
                }
                if (pessoaRepository.existsByEmail(dto.email.trim())) {
                    throw ConflitoException("email '${dto.email}' já está em uso")
                }
                val conhecimentos = buscarConhecimentos(dto.conhecimentoIds)
                val pessoa = Pessoa(
                    username = dto.username.trim(),
                    nomeCompleto = dto.nomeCompleto.trim(),
                    dataNascimento = dto.dataNascimento,
                    email = dto.email.trim(),
                    telefone = dto.telefone?.trim(),
                    senha = dto.senha,
                    conhecimentos = conhecimentos.toMutableSet()
                )
                pessoaRepository.save(pessoa).toResponseDTO()
            }!!
        }.subscribeOn(Schedulers.boundedElastic())

    override fun listarTodos(): Flux<PessoaResponseDTO> =
        Mono.fromCallable { pessoaRepository.findAll() }
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany { Flux.fromIterable(it) }
            .map { it.toResponseDTO() }

    override fun buscarPorId(id: Long): Mono<PessoaResponseDTO> =
        Mono.fromCallable {
            pessoaRepository.findById(id)
                .orElseThrow { RecursoNaoEncontradoException("Pessoa não encontrada: id=$id") }
                .toResponseDTO()
        }.subscribeOn(Schedulers.boundedElastic())

    override fun atualizar(id: Long, @Valid dto: PessoaUpdateDTO): Mono<PessoaResponseDTO> =
        Mono.fromCallable {
            transactionTemplate.execute {
                val pessoa = pessoaRepository.findById(id)
                    .orElseThrow { RecursoNaoEncontradoException("Pessoa não encontrada: id=$id") }
                if (pessoaRepository.existsByEmailAndIdNot(dto.email.trim(), id)) {
                    throw ConflitoException("email '${dto.email}' já está em uso")
                }
                val conhecimentos = buscarConhecimentos(dto.conhecimentoIds)
                pessoa.nomeCompleto = dto.nomeCompleto.trim()
                pessoa.dataNascimento = dto.dataNascimento
                pessoa.email = dto.email.trim()
                pessoa.telefone = dto.telefone?.trim()
                pessoa.conhecimentos = conhecimentos.toMutableSet()
                pessoaRepository.save(pessoa).toResponseDTO()
            }!!
        }.subscribeOn(Schedulers.boundedElastic())

    override fun deletar(id: Long): Mono<Void> =
        Mono.fromCallable {
            transactionTemplate.execute {
                pessoaRepository.findById(id)
                    .orElseThrow { RecursoNaoEncontradoException("Pessoa não encontrada: id=$id") }
                pessoaRepository.deleteById(id)
                true
            }
        }.subscribeOn(Schedulers.boundedElastic()).then()

    private fun buscarConhecimentos(ids: List<Long>) = ids.map { id ->
        conhecimentoRepository.findById(id)
            .orElseThrow { RegraNegocioException("Conhecimento não encontrado: id=$id") }
    }

    private fun Pessoa.toResponseDTO() = PessoaResponseDTO(
        id = id,
        username = username,
        nomeCompleto = nomeCompleto,
        dataNascimento = dataNascimento,
        email = email,
        telefone = telefone,
        conhecimentos = conhecimentos.map { ConhecimentoResponseDTO(id = it.id, nome = it.nome) }
    )
}
