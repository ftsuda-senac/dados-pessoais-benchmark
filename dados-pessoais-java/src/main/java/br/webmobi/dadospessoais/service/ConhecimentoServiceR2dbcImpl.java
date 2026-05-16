package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.repository.ConhecimentoR2dbcRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Service
@Profile("r2dbc")
public class ConhecimentoServiceR2dbcImpl implements ConhecimentoService {

    private final ConhecimentoR2dbcRepository repo;

    public ConhecimentoServiceR2dbcImpl(ConhecimentoR2dbcRepository repo) {
        this.repo = repo;
    }

    @Override
    public Flux<ConhecimentoResponseDTO> listarTodos() {
        return repo.findAll()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()));
    }
}
