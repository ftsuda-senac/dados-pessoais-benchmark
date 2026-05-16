package br.webmobi.dadospessoais.repository

import br.webmobi.dadospessoais.model.PessoaModel
import org.springframework.data.r2dbc.repository.R2dbcRepository
import reactor.core.publisher.Mono

interface PessoaR2dbcRepository : R2dbcRepository<PessoaModel, Long> {
    fun existsByUsername(username: String): Mono<Boolean>
    fun existsByEmail(email: String): Mono<Boolean>
    fun existsByEmailAndIdNot(email: String, id: Long): Mono<Boolean>
}
