package br.webmobi.dadospessoais.model

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table

// Synthetic PK to satisfy Spring Data R2DBC's single-column @Id requirement.
// The unique constraint (pessoa_id, conhecimento_id) is enforced at the database level.
@Table("pessoa_conhecimento")
data class PessoaConhecimentoModel(
    @Id val id: Long? = null,
    val pessoaId: Long = 0,
    val conhecimentoId: Long = 0
)
