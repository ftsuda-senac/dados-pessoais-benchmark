package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.entity.Conhecimento;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ConhecimentoRepository implements PanacheRepositoryBase<Conhecimento, Long> {}
