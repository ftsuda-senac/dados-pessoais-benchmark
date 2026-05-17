package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import br.webmobi.dadospessoais.exception.ConflitoException;
import br.webmobi.dadospessoais.exception.RecursoNaoEncontradoException;
import br.webmobi.dadospessoais.exception.RegraNegocioException;
import br.webmobi.dadospessoais.model.ConhecimentoModel;
import br.webmobi.dadospessoais.model.PessoaConhecimentoModel;
import br.webmobi.dadospessoais.model.PessoaModel;
import br.webmobi.dadospessoais.repository.ConhecimentoR2dbcRepository;
import br.webmobi.dadospessoais.repository.PessoaConhecimentoR2dbcRepository;
import br.webmobi.dadospessoais.repository.PessoaR2dbcRepository;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.validation.annotation.Validated;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Profile("r2dbc")
@Validated
public class PessoaServiceR2dbcImpl implements PessoaService {

    // Única query para listar todas as pessoas com seus conhecimentos (sem N+1).
    // LEFT JOIN garante retorno mesmo para pessoas sem conhecimentos (c_id = null nesse caso).
    // ORDER BY p.id é obrigatório para que bufferUntilChanged agrupe corretamente.
    private static final String SQL_LISTAR = """
            SELECT p.id, p.username, p.nome_completo, p.data_nascimento,
                   p.email, p.telefone, p.senha,
                   c.id AS c_id, c.nome AS c_nome
            FROM pessoa p
            LEFT JOIN pessoa_conhecimento pc ON pc.pessoa_id = p.id
            LEFT JOIN conhecimento c ON c.id = pc.conhecimento_id
            ORDER BY p.id
            """;

    private static final String SQL_BUSCAR = """
            SELECT p.id, p.username, p.nome_completo, p.data_nascimento,
                   p.email, p.telefone, p.senha,
                   c.id AS c_id, c.nome AS c_nome
            FROM pessoa p
            LEFT JOIN pessoa_conhecimento pc ON pc.pessoa_id = p.id
            LEFT JOIN conhecimento c ON c.id = pc.conhecimento_id
            WHERE p.id = :id
            """;

    private final PessoaR2dbcRepository pessoaRepository;
    private final ConhecimentoR2dbcRepository conhecimentoRepository;
    private final PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository;
    private final TransactionalOperator transactionalOperator;
    private final DatabaseClient databaseClient;

    public PessoaServiceR2dbcImpl(PessoaR2dbcRepository pessoaRepository,
                                   ConhecimentoR2dbcRepository conhecimentoRepository,
                                   PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository,
                                   TransactionalOperator transactionalOperator,
                                   DatabaseClient databaseClient) {
        this.pessoaRepository = pessoaRepository;
        this.conhecimentoRepository = conhecimentoRepository;
        this.pessoaConhecimentoRepository = pessoaConhecimentoRepository;
        this.transactionalOperator = transactionalOperator;
        this.databaseClient = databaseClient;
    }

    @Override
    public Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto) {
        var operation = Mono.zip(
                pessoaRepository.existsByUsername(dto.username().trim()),
                pessoaRepository.existsByEmail(dto.email().trim()))
            .flatMap(tuple -> {
                if (tuple.getT1()) return Mono.error(new ConflitoException("username '" + dto.username() + "' já está em uso"));
                if (tuple.getT2()) return Mono.error(new ConflitoException("email '" + dto.email() + "' já está em uso"));
                return validarConhecimentos(dto.conhecimentoIds());
            })
            .flatMap(conhecimentos -> {
                var pessoa = new PessoaModel(null, dto.username().trim(),
                    dto.nomeCompleto().trim(), dto.dataNascimento(),
                    dto.email().trim(),
                    dto.telefone() != null ? dto.telefone().trim() : null,
                    dto.senha());
                return pessoaRepository.save(pessoa)
                    .flatMap(saved -> salvarVinculos(saved.getId(), conhecimentos)
                        .then(Mono.just(toResponseDTO(saved, conhecimentos))));
            });
        return transactionalOperator.transactional(operation);
    }

    @Override
    public Flux<PessoaResponseDTO> listarTodos() {
        return databaseClient.sql(SQL_LISTAR)
            .fetch().all()
            .bufferUntilChanged(row -> row.get("id"))
            .map(this::rowsToResponseDTO);
    }

    @Override
    public Mono<PessoaResponseDTO> buscarPorId(Long id) {
        return databaseClient.sql(SQL_BUSCAR)
            .bind("id", id)
            .fetch().all()
            .collectList()
            .flatMap(rows -> rows.isEmpty()
                ? Mono.error(new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id))
                : Mono.just(rowsToResponseDTO(rows)));
    }

    @Override
    public Mono<PessoaResponseDTO> atualizar(Long id, @Valid PessoaUpdateDTO dto) {
        var operation = pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id)))
            .flatMap(pessoa ->
                pessoaRepository.existsByEmailAndIdNot(dto.email().trim(), id)
                    .flatMap(emailConflito -> {
                        if (emailConflito) return Mono.error(new ConflitoException("email '" + dto.email() + "' já está em uso"));
                        return validarConhecimentos(dto.conhecimentoIds());
                    })
                    .flatMap(conhecimentos -> {
                        var atualizada = new PessoaModel(
                            pessoa.getId(), pessoa.getUsername(),
                            dto.nomeCompleto().trim(), dto.dataNascimento(),
                            dto.email().trim(),
                            dto.telefone() != null ? dto.telefone().trim() : null,
                            pessoa.getSenha());
                        return pessoaConhecimentoRepository.deleteByPessoaId(id)
                            .then(salvarVinculos(id, conhecimentos))
                            .then(pessoaRepository.save(atualizada))
                            .map(saved -> toResponseDTO(saved, conhecimentos));
                    })
            );
        return transactionalOperator.transactional(operation);
    }

    @Override
    public Mono<Void> deletar(Long id) {
        // ON DELETE CASCADE na FK pessoa_conhecimento garante remoção dos vínculos
        // automaticamente — não é necessário deleteByPessoaId explícito.
        var operation = pessoaRepository.existsById(id)
            .flatMap(exists -> exists
                ? pessoaRepository.deleteById(id)
                : Mono.error(new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id)));
        return transactionalOperator.transactional(operation);
    }

    // findAllById gera SELECT ... WHERE id IN (...) — uma única query em vez de N findById.
    private Mono<List<ConhecimentoModel>> validarConhecimentos(List<Long> ids) {
        return conhecimentoRepository.findAllById(ids)
            .collectList()
            .flatMap(encontrados -> {
                if (encontrados.size() != ids.size()) {
                    Set<Long> encontradosIds = encontrados.stream()
                        .map(ConhecimentoModel::getId).collect(Collectors.toSet());
                    Long invalido = ids.stream()
                        .filter(cid -> !encontradosIds.contains(cid))
                        .findFirst().orElseThrow();
                    return Mono.error(new RegraNegocioException("Conhecimento não encontrado: id=" + invalido));
                }
                return Mono.just(encontrados);
            });
    }

    // saveAll agrupa os inserts em vez de N saves individuais concorrentes.
    private Mono<Void> salvarVinculos(Long pessoaId, List<ConhecimentoModel> conhecimentos) {
        var vinculos = conhecimentos.stream()
            .map(c -> new PessoaConhecimentoModel(pessoaId, c.getId()))
            .toList();
        return pessoaConhecimentoRepository.saveAll(vinculos).then();
    }

    // Converte as linhas do JOIN em DTO. c_id = null indica LEFT JOIN sem conhecimento.
    private PessoaResponseDTO rowsToResponseDTO(List<Map<String, Object>> rows) {
        var first = rows.get(0);
        var conhecimentos = rows.stream()
            .filter(row -> row.get("c_id") != null)
            .map(row -> new ConhecimentoResponseDTO(
                (Long) row.get("c_id"),
                (String) row.get("c_nome")))
            .toList();
        return new PessoaResponseDTO(
            (Long) first.get("id"),
            (String) first.get("username"),
            (String) first.get("nome_completo"),
            (LocalDate) first.get("data_nascimento"),
            (String) first.get("email"),
            (String) first.get("telefone"),
            conhecimentos);
    }

    private PessoaResponseDTO toResponseDTO(PessoaModel pessoa, List<ConhecimentoModel> conhecimentos) {
        var dtos = conhecimentos.stream()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
            .toList();
        return new PessoaResponseDTO(pessoa.getId(), pessoa.getUsername(),
            pessoa.getNomeCompleto(), pessoa.getDataNascimento(),
            pessoa.getEmail(), pessoa.getTelefone(), dtos);
    }
}
