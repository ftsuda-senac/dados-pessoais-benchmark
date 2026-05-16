package br.webmobi.dadospessoais.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.r2dbc.mapping.R2dbcMappingContext;
import org.springframework.data.r2dbc.repository.config.EnableR2dbcRepositories;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;

@Configuration
@Profile("r2dbc")
@EnableR2dbcRepositories(basePackages = "br.webmobi.dadospessoais.repository")
public class R2dbcConfig {

    @Bean
    public TransactionalOperator transactionalOperator(R2dbcTransactionManager tm) {
        return TransactionalOperator.create(tm);
    }

    @Bean
    public R2dbcMappingContext r2dbcMappingContext() {
        var context = new R2dbcMappingContext();
        context.setForceQuote(false);
        return context;
    }
}
