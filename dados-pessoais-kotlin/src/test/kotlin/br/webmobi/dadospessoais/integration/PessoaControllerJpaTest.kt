package br.webmobi.dadospessoais.integration

import org.springframework.test.context.TestPropertySource

// Banco isolado para não interferir com DadosPessoaisApplicationTests (que usa dadospessoaisdb
// com webEnvironment=MOCK) nem com PessoaControllerR2dbcTest.
@TestPropertySource(properties = ["spring.datasource.url=jdbc:h2:mem:testdb_jpa;DB_CLOSE_DELAY=-1"])
class PessoaControllerJpaTest : AbstractPessoaControllerTest()
