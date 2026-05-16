package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.repository.ConhecimentoJpaRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Service
@Profile("!r2dbc")
public class ConhecimentoServiceJpaImpl implements ConhecimentoService {

    private final ConhecimentoJpaRepository repo;

    public ConhecimentoServiceJpaImpl(ConhecimentoJpaRepository repo) {
        this.repo = repo;
    }

    @Override
    public Flux<ConhecimentoResponseDTO> listarTodos() {
        return Mono.fromCallable(() -> repo.findAll())
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany(Flux::fromIterable)
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()));
    }
}
