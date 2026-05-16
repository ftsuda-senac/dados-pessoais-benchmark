package br.webmobi.dadospessoais.repository;

import br.webmobi.dadospessoais.entity.Pessoa;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PessoaJpaRepository extends JpaRepository<Pessoa, Long> {
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    boolean existsByEmailAndIdNot(String email, Long id);
}
