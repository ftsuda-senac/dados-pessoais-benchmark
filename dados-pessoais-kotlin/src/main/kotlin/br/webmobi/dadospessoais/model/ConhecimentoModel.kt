package br.webmobi.dadospessoais.model

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table

@Table("conhecimento")
data class ConhecimentoModel(
    @Id val id: Long? = null,
    val nome: String = ""
)
