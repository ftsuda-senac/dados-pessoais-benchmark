package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO
import br.webmobi.dadospessoais.dto.PessoaRequestDTO
import br.webmobi.dadospessoais.dto.PessoaResponseDTO
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO
import br.webmobi.dadospessoais.exception.ConflitoException
import br.webmobi.dadospessoais.exception.RecursoNaoEncontradoException
import br.webmobi.dadospessoais.exception.RegraNegocioException
import br.webmobi.dadospessoais.model.ConhecimentoModel
import br.webmobi.dadospessoais.model.PessoaConhecimentoModel
import br.webmobi.dadospessoais.model.PessoaModel
import br.webmobi.dadospessoais.repository.ConhecimentoR2dbcRepository
import br.webmobi.dadospessoais.repository.PessoaConhecimentoR2dbcRepository
import br.webmobi.dadospessoais.repository.PessoaR2dbcRepository
import jakarta.validation.Valid
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import org.springframework.transaction.reactive.TransactionalOperator
import org.springframework.validation.annotation.Validated
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@Service
@Profile("r2dbc")
@Validated
class PessoaServiceR2dbcImpl(
    private val pessoaRepository: PessoaR2dbcRepository,
    private val conhecimentoRepository: ConhecimentoR2dbcRepository,
    private val pessoaConhecimentoR2dbcRepository: PessoaConhecimentoR2dbcRepository,
    private val transactionalOperator: TransactionalOperator
) : PessoaService {

    override fun criar(@Valid dto: PessoaRequestDTO): Mono<PessoaResponseDTO> {
        val operation = pessoaRepository.existsByUsername(dto.username.trim())
            .flatMap { exists ->
                if (exists) Mono.error<Boolean>(ConflitoException("username '${dto.username}' já está em uso"))
                else pessoaRepository.existsByEmail(dto.email.trim())
            }
            .flatMap { exists ->
                if (exists) Mono.error<List<ConhecimentoModel>>(ConflitoException("email '${dto.email}' já está em uso"))
                else validarConhecimentos(dto.conhecimentoIds)
            }
            .flatMap { conhecimentos ->
                val pessoa = PessoaModel(
                    username = dto.username.trim(),
                    nomeCompleto = dto.nomeCompleto.trim(),
                    dataNascimento = dto.dataNascimento,
                    email = dto.email.trim(),
                    telefone = dto.telefone?.trim(),
                    senha = dto.senha
                )
                pessoaRepository.save(pessoa).flatMap { saved ->
                    salvarVinculos(saved.id!!, conhecimentos)
                        .then(Mono.just(saved.toResponseDTO(conhecimentos)))
                }
            }
        return transactionalOperator.transactional(operation)
    }

    override fun listarTodos(): Flux<PessoaResponseDTO> =
        pessoaRepository.findAll().flatMap { pessoa ->
            carregarConhecimentos(pessoa.id!!).map { conhecimentos ->
                pessoa.toResponseDTO(conhecimentos)
            }
        }

    override fun buscarPorId(id: Long): Mono<PessoaResponseDTO> =
        pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(RecursoNaoEncontradoException("Pessoa não encontrada: id=$id")))
            .flatMap { pessoa ->
                carregarConhecimentos(id).map { conhecimentos ->
                    pessoa.toResponseDTO(conhecimentos)
                }
            }

    override fun atualizar(id: Long, @Valid dto: PessoaUpdateDTO): Mono<PessoaResponseDTO> {
        val operation = pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(RecursoNaoEncontradoException("Pessoa não encontrada: id=$id")))
            .flatMap { pessoa ->
                pessoaRepository.existsByEmailAndIdNot(dto.email.trim(), id)
                    .flatMap { emailConflito ->
                        if (emailConflito) Mono.error<List<ConhecimentoModel>>(ConflitoException("email '${dto.email}' já está em uso"))
                        else validarConhecimentos(dto.conhecimentoIds)
                    }
                    .flatMap { conhecimentos ->
                        val atualizada = pessoa.copy(
                            nomeCompleto = dto.nomeCompleto.trim(),
                            dataNascimento = dto.dataNascimento,
                            email = dto.email.trim(),
                            telefone = dto.telefone?.trim()
                        )
                        pessoaConhecimentoR2dbcRepository.deleteByPessoaId(id)
                            .then(salvarVinculos(id, conhecimentos))
                            .then(pessoaRepository.save(atualizada))
                            .map { it.toResponseDTO(conhecimentos) }
                    }
            }
        return transactionalOperator.transactional(operation)
    }

    override fun deletar(id: Long): Mono<Void> {
        val operation = pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(RecursoNaoEncontradoException("Pessoa não encontrada: id=$id")))
            .flatMap {
                pessoaConhecimentoR2dbcRepository.deleteByPessoaId(id)
                    .then(pessoaRepository.deleteById(id))
            }
        return transactionalOperator.transactional(operation)
    }

    private fun validarConhecimentos(ids: List<Long>): Mono<List<ConhecimentoModel>> =
        Flux.fromIterable(ids)
            .flatMap { id ->
                conhecimentoRepository.findById(id)
                    .switchIfEmpty(Mono.error(RegraNegocioException("Conhecimento não encontrado: id=$id")))
            }
            .collectList()

    private fun carregarConhecimentos(pessoaId: Long): Mono<List<ConhecimentoModel>> =
        pessoaConhecimentoR2dbcRepository.findByPessoaId(pessoaId)
            .flatMap { pc -> conhecimentoRepository.findById(pc.conhecimentoId) }
            .collectList()

    private fun salvarVinculos(pessoaId: Long, conhecimentos: List<ConhecimentoModel>): Mono<Void> =
        Flux.fromIterable(conhecimentos)
            .flatMap { c ->
                pessoaConhecimentoR2dbcRepository.save(
                    PessoaConhecimentoModel(pessoaId = pessoaId, conhecimentoId = c.id!!)
                )
            }
            .then()

    private fun PessoaModel.toResponseDTO(conhecimentos: List<ConhecimentoModel>) = PessoaResponseDTO(
        id = id!!,
        username = username,
        nomeCompleto = nomeCompleto,
        dataNascimento = dataNascimento,
        email = email,
        telefone = telefone,
        conhecimentos = conhecimentos.map { ConhecimentoResponseDTO(id = it.id!!, nome = it.nome) }
    )
}
