package br.webmobi.dadospessoais.dto

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PastOrPresent
import java.time.LocalDate

data class PessoaRequestDTO(
    @field:NotBlank(message = "username é obrigatório")
    val username: String,

    @field:NotBlank(message = "nomeCompleto é obrigatório")
    val nomeCompleto: String,

    @field:NotNull(message = "dataNascimento é obrigatória")
    @field:PastOrPresent(message = "dataNascimento não pode ser uma data futura")
    val dataNascimento: LocalDate,

    @field:NotBlank(message = "email é obrigatório")
    @field:Email(message = "email inválido")
    val email: String,

    val telefone: String?,

    @field:NotBlank(message = "senha é obrigatória")
    val senha: String,

    @field:NotEmpty(message = "deve informar ao menos um conhecimento")
    val conhecimentoIds: List<Long>
)
