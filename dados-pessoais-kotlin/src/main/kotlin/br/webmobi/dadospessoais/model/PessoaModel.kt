package br.webmobi.dadospessoais.model

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDate

@Table("pessoa")
data class PessoaModel(
    @Id val id: Long? = null,
    val username: String = "",
    val nomeCompleto: String = "",
    val dataNascimento: LocalDate = LocalDate.now(),
    val email: String = "",
    val telefone: String? = null,
    val senha: String = ""
)
