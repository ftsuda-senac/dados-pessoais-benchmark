package br.webmobi.dadospessoais.repository

import br.webmobi.dadospessoais.model.ConhecimentoModel
import org.springframework.data.r2dbc.repository.R2dbcRepository

interface ConhecimentoR2dbcRepository : R2dbcRepository<ConhecimentoModel, Long>
