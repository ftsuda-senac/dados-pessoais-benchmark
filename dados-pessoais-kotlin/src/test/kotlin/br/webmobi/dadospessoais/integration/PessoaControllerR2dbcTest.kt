package br.webmobi.dadospessoais.integration

import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestPropertySource

// Banco isolado para garantir que schema.sql e data.sql rodem em base vazia,
// sem conflito com o banco JPA (dadospessoaisdb) que pode já ter os conhecimentos inseridos.
@ActiveProfiles("r2dbc")
@TestPropertySource(properties = ["spring.r2dbc.url=r2dbc:h2:mem:///testdb_r2dbc;DB_CLOSE_DELAY=-1"])
class PessoaControllerR2dbcTest : AbstractPessoaControllerTest()
