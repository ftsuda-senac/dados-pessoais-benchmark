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
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Service
import org.springframework.transaction.reactive.TransactionalOperator
import org.springframework.validation.annotation.Validated
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.LocalDate

@Service
@Profile("r2dbc")
@Validated
class PessoaServiceR2dbcImpl(
    private val pessoaRepository: PessoaR2dbcRepository,
    private val conhecimentoRepository: ConhecimentoR2dbcRepository,
    private val pessoaConhecimentoR2dbcRepository: PessoaConhecimentoR2dbcRepository,
    private val transactionalOperator: TransactionalOperator,
    private val databaseClient: DatabaseClient
) : PessoaService {

    companion object {
        // Única query para listar todas as pessoas com seus conhecimentos (sem N+1).
        // LEFT JOIN garante retorno mesmo para pessoas sem conhecimentos (c_id = null nesse caso).
        // ORDER BY p.id é obrigatório para que bufferUntilChanged agrupe corretamente.
        private const val SQL_LISTAR = """
            SELECT p.id, p.username, p.nome_completo, p.data_nascimento,
                   p.email, p.telefone, p.senha,
                   c.id AS c_id, c.nome AS c_nome
            FROM pessoa p
            LEFT JOIN pessoa_conhecimento pc ON pc.pessoa_id = p.id
            LEFT JOIN conhecimento c ON c.id = pc.conhecimento_id
            ORDER BY p.id"""

        private const val SQL_BUSCAR = """
            SELECT p.id, p.username, p.nome_completo, p.data_nascimento,
                   p.email, p.telefone, p.senha,
                   c.id AS c_id, c.nome AS c_nome
            FROM pessoa p
            LEFT JOIN pessoa_conhecimento pc ON pc.pessoa_id = p.id
            LEFT JOIN conhecimento c ON c.id = pc.conhecimento_id
            WHERE p.id = :id"""
    }

    override fun criar(@Valid dto: PessoaRequestDTO): Mono<PessoaResponseDTO> {
        val operation = Mono.zip(
            pessoaRepository.existsByUsername(dto.username.trim()),
            pessoaRepository.existsByEmail(dto.email.trim())
        ).flatMap { tuple ->
            when {
                tuple.t1 -> Mono.error(ConflitoException("username '${dto.username}' já está em uso"))
                tuple.t2 -> Mono.error(ConflitoException("email '${dto.email}' já está em uso"))
                else -> validarConhecimentos(dto.conhecimentoIds)
            }
        }.flatMap { conhecimentos ->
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
        databaseClient.sql(SQL_LISTAR)
            .fetch().all()
            .bufferUntilChanged { it["id"]!! }
            .map { rows -> rows.toResponseDTO() }

    override fun buscarPorId(id: Long): Mono<PessoaResponseDTO> =
        databaseClient.sql(SQL_BUSCAR)
            .bind("id", id)
            .fetch().all()
            .collectList()
            .flatMap { rows ->
                if (rows.isEmpty()) Mono.error(RecursoNaoEncontradoException("Pessoa não encontrada: id=$id"))
                else Mono.just(rows.toResponseDTO())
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
        // ON DELETE CASCADE na FK pessoa_conhecimento garante remoção dos vínculos
        // automaticamente — não é necessário deleteByPessoaId explícito.
        val operation = pessoaRepository.existsById(id)
            .flatMap { exists ->
                if (exists) pessoaRepository.deleteById(id)
                else Mono.error(RecursoNaoEncontradoException("Pessoa não encontrada: id=$id"))
            }
        return transactionalOperator.transactional(operation)
    }

    // findAllById gera SELECT ... WHERE id IN (...) — uma única query em vez de N findById.
    private fun validarConhecimentos(ids: List<Long>): Mono<List<ConhecimentoModel>> =
        conhecimentoRepository.findAllById(ids)
            .collectList()
            .flatMap { encontrados ->
                if (encontrados.size != ids.size) {
                    val encontradosIds = encontrados.map { it.id!! }.toSet()
                    val invalido = ids.first { it !in encontradosIds }
                    Mono.error(RegraNegocioException("Conhecimento não encontrado: id=$invalido"))
                } else {
                    Mono.just(encontrados)
                }
            }

    // saveAll agrupa os inserts em vez de N saves individuais concorrentes.
    private fun salvarVinculos(pessoaId: Long, conhecimentos: List<ConhecimentoModel>): Mono<Void> {
        val vinculos = conhecimentos.map { PessoaConhecimentoModel(pessoaId = pessoaId, conhecimentoId = it.id!!) }
        return pessoaConhecimentoR2dbcRepository.saveAll(vinculos).then()
    }

    // Converte as linhas do JOIN em DTO. c_id = null indica LEFT JOIN sem conhecimento.
    private fun List<Map<String, Any>>.toResponseDTO(): PessoaResponseDTO {
        val first = this.first()
        val conhecimentos = this
            .filter { it["c_id"] != null }
            .map { ConhecimentoResponseDTO(id = it["c_id"] as Long, nome = it["c_nome"] as String) }
        return PessoaResponseDTO(
            id = first["id"] as Long,
            username = first["username"] as String,
            nomeCompleto = first["nome_completo"] as String,
            dataNascimento = first["data_nascimento"] as LocalDate,
            email = first["email"] as String,
            telefone = first["telefone"] as String?,
            conhecimentos = conhecimentos
        )
    }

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
