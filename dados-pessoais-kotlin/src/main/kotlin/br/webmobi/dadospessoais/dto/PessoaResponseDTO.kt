package br.webmobi.dadospessoais.dto

import java.time.LocalDate

data class PessoaResponseDTO(
    val id: Long,
    val username: String,
    val nomeCompleto: String,
    val dataNascimento: LocalDate,
    val email: String,
    val telefone: String?,
    val conhecimentos: List<ConhecimentoResponseDTO>
)
