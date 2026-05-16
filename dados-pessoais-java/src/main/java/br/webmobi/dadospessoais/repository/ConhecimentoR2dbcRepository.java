package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.model.ConhecimentoModel;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface ConhecimentoR2dbcRepository extends ReactiveCrudRepository<ConhecimentoModel, Long> {}
