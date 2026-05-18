package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import br.webmobi.dadospessoais.entity.Conhecimento;
import br.webmobi.dadospessoais.entity.Pessoa;
import br.webmobi.dadospessoais.exception.ConflitoException;
import br.webmobi.dadospessoais.exception.RecursoNaoEncontradoException;
import br.webmobi.dadospessoais.exception.RegraNegocioException;
import br.webmobi.dadospessoais.repository.ConhecimentoRepository;
import br.webmobi.dadospessoais.repository.PessoaRepository;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@ApplicationScoped
public class PessoaService {

    @Inject
    PessoaRepository pessoaRepository;

    @Inject
    ConhecimentoRepository conhecimentoRepository;

    @WithTransaction
    public Uni<PessoaResponseDTO> criar(PessoaRequestDTO dto) {
        return pessoaRepository.existsByUsername(dto.username().trim())
            .flatMap(exists -> {
                if (exists) throw new ConflitoException("username '" + dto.username() + "' já está em uso");
                return pessoaRepository.existsByEmail(dto.email().trim());
            })
            .flatMap(exists -> {
                if (exists) throw new ConflitoException("email '" + dto.email() + "' já está em uso");
                return fetchConhecimentos(dto.conhecimentoIds());
            })
            .flatMap(conhecimentos -> {
                var pessoa = new Pessoa();
                pessoa.setUsername(dto.username().trim());
                pessoa.setNomeCompleto(dto.nomeCompleto().trim());
                pessoa.setDataNascimento(dto.dataNascimento());
                pessoa.setEmail(dto.email().trim());
                pessoa.setTelefone(dto.telefone() != null ? dto.telefone().trim() : null);
                pessoa.setSenha(dto.senha());
                pessoa.setConhecimentos(new HashSet<>(conhecimentos));
                // Carry conhecimentos through to build the DTO without accessing the LAZY
                // association on the persisted entity (which may be an uninitialized proxy).
                return pessoaRepository.persist(pessoa)
                    .map(persisted -> toDTOWith(persisted, conhecimentos));
            });
    }

    @WithSession
    public Uni<List<PessoaResponseDTO>> listarTodos() {
        return pessoaRepository.listAllWithConhecimentos()
            .map(list -> list.stream().map(this::toDTO).toList());
    }

    @WithSession
    public Uni<PessoaResponseDTO> buscarPorId(Long id) {
        return pessoaRepository.findByIdWithConhecimentos(id)
            .onItem().ifNull().failWith(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id))
            .map(this::toDTO);
    }

    @WithTransaction
    public Uni<PessoaResponseDTO> atualizar(Long id, PessoaUpdateDTO dto) {
        return pessoaRepository.findByIdWithConhecimentos(id)
            .onItem().ifNull().failWith(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id))
            .flatMap(pessoa ->
                pessoaRepository.existsByEmailAndIdNot(dto.email().trim(), id)
                    .flatMap(exists -> {
                        if (exists) throw new ConflitoException("email '" + dto.email() + "' já está em uso");
                        return fetchConhecimentos(dto.conhecimentoIds());
                    })
                    .map(conhecimentos -> {
                        pessoa.setNomeCompleto(dto.nomeCompleto().trim());
                        pessoa.setDataNascimento(dto.dataNascimento());
                        pessoa.setEmail(dto.email().trim());
                        pessoa.setTelefone(dto.telefone() != null ? dto.telefone().trim() : null);
                        // Modifying the loaded PersistentSet in-place; Hibernate dirty-checks it.
                        pessoa.getConhecimentos().clear();
                        pessoa.getConhecimentos().addAll(conhecimentos);
                        return pessoa;
                    })
            )
            .map(this::toDTO);
    }

    @WithTransaction
    public Uni<Void> deletar(Long id) {
        return pessoaRepository.findById(id)
            .onItem().ifNull().failWith(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id))
            .chain(pessoa -> pessoaRepository.delete(pessoa));
    }

    // Single IN query — replaces N individual findById calls (one per conhecimento ID).
    private Uni<List<Conhecimento>> fetchConhecimentos(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        var uniqueIds = ids.stream().distinct().toList();
        return conhecimentoRepository.list("id in ?1", uniqueIds)
            .flatMap(found -> {
                if (found.size() < uniqueIds.size()) {
                    Set<Long> foundIds = found.stream()
                        .map(Conhecimento::getId)
                        .collect(Collectors.toSet());
                    Long missingId = uniqueIds.stream()
                        .filter(i -> !foundIds.contains(i))
                        .findFirst()
                        .orElseThrow();
                    return Uni.createFrom().failure(
                        new RegraNegocioException("Conhecimento não encontrado: id=" + missingId));
                }
                return Uni.createFrom().item(found);
            });
    }

    // Used when the association was loaded via JOIN FETCH (buscarPorId, listarTodos, atualizar).
    private PessoaResponseDTO toDTO(Pessoa pessoa) {
        return toDTOWith(pessoa, List.copyOf(pessoa.getConhecimentos()));
    }

    // Used when the conhecimentos list is already in-memory (criar), avoiding
    // access to the LAZY association on the newly persisted entity.
    private PessoaResponseDTO toDTOWith(Pessoa pessoa, List<Conhecimento> conhecimentos) {
        var dtos = conhecimentos.stream()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
            .toList();
        return new PessoaResponseDTO(
            pessoa.getId(), pessoa.getUsername(), pessoa.getNomeCompleto(),
            pessoa.getDataNascimento(), pessoa.getEmail(), pessoa.getTelefone(), dtos);
    }
}
