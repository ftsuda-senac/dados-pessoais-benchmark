package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.entity.Conhecimento;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConhecimentoJpaRepository extends JpaRepository<Conhecimento, Long> {}
