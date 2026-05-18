package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.repository.ConhecimentoRepository;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;

@ApplicationScoped
public class ConhecimentoService {

    @Inject
    ConhecimentoRepository repo;

    @WithSession
    public Uni<List<ConhecimentoResponseDTO>> listarTodos() {
        return repo.listAll()
            .map(list -> list.stream()
                .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
                .toList());
    }
}
