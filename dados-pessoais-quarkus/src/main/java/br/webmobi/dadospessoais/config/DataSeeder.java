package br.webmobi.dadospessoais.config;

import br.webmobi.dadospessoais.entity.Conhecimento;
import br.webmobi.dadospessoais.repository.ConhecimentoRepository;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.vertx.VertxContextSupport;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.List;

@ApplicationScoped
public class DataSeeder {

    @Inject
    ConhecimentoRepository repo;

    // StartupEvent fires on the main thread, which has no Vert.x context.
    // VertxContextSupport.subscribeAndAwait() creates a duplicated Vert.x context,
    // runs the reactive pipeline on it, and blocks the caller thread until done.
    void onStart(@Observes StartupEvent ev) {
        var nomes = List.of("Java", "Kotlin", "Python", "JavaScript", "TypeScript");

        try {
            VertxContextSupport.subscribeAndAwait(() ->
                Panache.withTransaction(() ->
                    Multi.createFrom().iterable(nomes)
                        .onItem().transformToUniAndConcatenate(nome ->
                            repo.find("nome", nome).firstResult()
                                .flatMap(existing -> {
                                    if (existing != null) return Uni.createFrom().voidItem();
                                    return repo.persist(new Conhecimento(null, nome)).replaceWithVoid();
                                })
                        )
                        .collect().asList()
                        .replaceWithVoid()
                )
            );
        } catch (Throwable e) {
            throw new RuntimeException("Falha ao carregar dados iniciais", e);
        }
    }
}
