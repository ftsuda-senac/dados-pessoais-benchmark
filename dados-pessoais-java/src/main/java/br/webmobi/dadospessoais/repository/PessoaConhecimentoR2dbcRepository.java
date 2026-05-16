package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.model.PessoaConhecimentoModel;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface PessoaConhecimentoR2dbcRepository
        extends ReactiveCrudRepository<PessoaConhecimentoModel, Long> {
    Flux<PessoaConhecimentoModel> findByPessoaId(Long pessoaId);
    Mono<Void> deleteByPessoaId(Long pessoaId);
}
