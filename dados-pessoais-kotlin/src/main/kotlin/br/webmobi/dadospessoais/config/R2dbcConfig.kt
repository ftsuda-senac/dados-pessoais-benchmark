package br.webmobi.dadospessoais.config

import io.r2dbc.spi.ConnectionFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.data.r2dbc.mapping.R2dbcMappingContext
import org.springframework.r2dbc.connection.R2dbcTransactionManager
import org.springframework.transaction.reactive.TransactionalOperator

// @EnableR2dbcRepositories é omitido intencionalmente.
// O scan de repositórios R2DBC é controlado exclusivamente por
// spring.data.r2dbc.repositories.enabled=true em application-r2dbc.properties,
// via R2dbcRepositoriesAutoConfiguration. Isso evita que o AOT processe
// @EnableR2dbcRepositories em contextos sem o perfil r2dbc ativo.
@Configuration
@Profile("r2dbc")
class R2dbcConfig {

    @Bean
    fun transactionalOperator(connectionFactory: ConnectionFactory): TransactionalOperator =
        TransactionalOperator.create(R2dbcTransactionManager(connectionFactory))

    // H2 R2DBC não suporta SELECT "table".* FROM "table" (identificadores entre aspas
    // como prefixo de * no SELECT). Desabilitar forceQuote gera SELECT table.* FROM table,
    // que é aceito pelo driver.
    @Bean
    fun r2dbcMappingContext(): R2dbcMappingContext {
        val context = R2dbcMappingContext()
        context.isForceQuote = false
        return context
    }
}
