package br.webmobi.dadospessoais.repository

import br.webmobi.dadospessoais.model.PessoaConhecimentoModel
import org.springframework.data.r2dbc.repository.R2dbcRepository
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

interface PessoaConhecimentoR2dbcRepository : R2dbcRepository<PessoaConhecimentoModel, Long> {
    fun findByPessoaId(pessoaId: Long): Flux<PessoaConhecimentoModel>
    fun deleteByPessoaId(pessoaId: Long): Mono<Long>
}
