package br.webmobi.dadospessoais.integration;

import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:dadospessoaisdbjpa;DB_CLOSE_DELAY=-1")
class PessoaControllerJpaTest extends AbstractPessoaControllerTest {}
