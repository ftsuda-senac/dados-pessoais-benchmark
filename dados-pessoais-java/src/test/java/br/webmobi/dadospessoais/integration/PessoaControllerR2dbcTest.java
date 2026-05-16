package br.webmobi.dadospessoais.integration;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@ActiveProfiles("r2dbc")
@TestPropertySource(properties = "spring.r2dbc.url=r2dbc:h2:mem:///dadospessoaisdbr2dbc;DB_CLOSE_DELAY=-1")
class PessoaControllerR2dbcTest extends AbstractPessoaControllerTest {}
