package br.webmobi.dadospessoais.repository

import br.webmobi.dadospessoais.entity.Pessoa
import org.springframework.data.jpa.repository.JpaRepository

interface PessoaJpaRepository : JpaRepository<Pessoa, Long> {
    fun existsByUsername(username: String): Boolean
    fun existsByEmail(email: String): Boolean
    fun existsByEmailAndIdNot(email: String, id: Long): Boolean
}
