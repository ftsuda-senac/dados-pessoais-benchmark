package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.entity.Pessoa;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;

@ApplicationScoped
public class PessoaRepository implements PanacheRepositoryBase<Pessoa, Long> {

    public Uni<Boolean> existsByUsername(String username) {
        return find("username", username).count().map(c -> c > 0);
    }

    public Uni<Boolean> existsByEmail(String email) {
        return find("email", email).count().map(c -> c > 0);
    }

    public Uni<Boolean> existsByEmailAndIdNot(String email, Long id) {
        return find("email = ?1 and id != ?2", email, id).count().map(c -> c > 0);
    }

    // Single JOIN query — replaces findById + automatic secondary SELECT on EAGER.
    public Uni<Pessoa> findByIdWithConhecimentos(Long id) {
        return find("SELECT p FROM Pessoa p LEFT JOIN FETCH p.conhecimentos WHERE p.id = ?1", id)
            .firstResult();
    }

    // DISTINCT prevents duplicate rows when the join expands the result set.
    public Uni<List<Pessoa>> listAllWithConhecimentos() {
        return list("SELECT DISTINCT p FROM Pessoa p LEFT JOIN FETCH p.conhecimentos");
    }
}
