package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.model.PessoaModel;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Mono;

public interface PessoaR2dbcRepository extends ReactiveCrudRepository<PessoaModel, Long> {
    Mono<Boolean> existsByUsername(String username);
    Mono<Boolean> existsByEmail(String email);
    Mono<Boolean> existsByEmailAndIdNot(String email, Long id);
}
