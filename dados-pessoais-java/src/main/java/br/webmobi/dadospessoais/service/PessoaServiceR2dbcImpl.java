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
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.validation.annotation.Validated;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@Profile("r2dbc")
@Validated
public class PessoaServiceR2dbcImpl implements PessoaService {

    private final PessoaR2dbcRepository pessoaRepository;
    private final ConhecimentoR2dbcRepository conhecimentoRepository;
    private final PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository;
    private final TransactionalOperator transactionalOperator;

    public PessoaServiceR2dbcImpl(PessoaR2dbcRepository pessoaRepository,
                                   ConhecimentoR2dbcRepository conhecimentoRepository,
                                   PessoaConhecimentoR2dbcRepository pessoaConhecimentoRepository,
                                   TransactionalOperator transactionalOperator) {
        this.pessoaRepository = pessoaRepository;
        this.conhecimentoRepository = conhecimentoRepository;
        this.pessoaConhecimentoRepository = pessoaConhecimentoRepository;
        this.transactionalOperator = transactionalOperator;
    }

    @Override
    public Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto) {
        var operation = pessoaRepository.existsByUsername(dto.username().trim())
            .flatMap(exists -> {
                if (exists) return Mono.error(new ConflitoException("username '" + dto.username() + "' já está em uso"));
                return pessoaRepository.existsByEmail(dto.email().trim());
            })
            .flatMap(exists -> {
                if ((Boolean) exists) return Mono.error(new ConflitoException("email '" + dto.email() + "' já está em uso"));
                return validarConhecimentos(dto.conhecimentoIds());
            })
            .flatMap(conhecimentos -> {
                var pessoa = new PessoaModel(null, dto.username().trim(),
                    dto.nomeCompleto().trim(), dto.dataNascimento(),
                    dto.email().trim(),
                    dto.telefone() != null ? dto.telefone().trim() : null,
                    dto.senha());
                return pessoaRepository.save(pessoa)
                    .flatMap(saved -> salvarVinculos(saved.getId(), (List<ConhecimentoModel>) conhecimentos)
                        .then(Mono.just(toResponseDTO(saved, (List<ConhecimentoModel>) conhecimentos))));
            });
        return transactionalOperator.transactional(operation);
    }

    @Override
    public Flux<PessoaResponseDTO> listarTodos() {
        return pessoaRepository.findAll()
            .flatMap(pessoa -> carregarConhecimentos(pessoa.getId())
                .map(conhecimentos -> toResponseDTO(pessoa, conhecimentos)));
    }

    @Override
    public Mono<PessoaResponseDTO> buscarPorId(Long id) {
        return pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id)))
            .flatMap(pessoa -> carregarConhecimentos(pessoa.getId())
                .map(conhecimentos -> toResponseDTO(pessoa, conhecimentos)));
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
                            .then(salvarVinculos(id, (List<ConhecimentoModel>) conhecimentos))
                            .then(pessoaRepository.save(atualizada))
                            .map(saved -> toResponseDTO(saved, (List<ConhecimentoModel>) conhecimentos));
                    })
            );
        return transactionalOperator.transactional(operation);
    }

    @Override
    public Mono<Void> deletar(Long id) {
        var operation = pessoaRepository.findById(id)
            .switchIfEmpty(Mono.error(new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id)))
            .flatMap(pessoa -> pessoaConhecimentoRepository.deleteByPessoaId(id)
                .then(pessoaRepository.deleteById(id)));
        return transactionalOperator.transactional(operation);
    }

    private Mono<List<ConhecimentoModel>> validarConhecimentos(List<Long> ids) {
        return Flux.fromIterable(ids)
            .flatMap(id -> conhecimentoRepository.findById(id)
                .switchIfEmpty(Mono.error(new RegraNegocioException("Conhecimento não encontrado: id=" + id))))
            .collectList();
    }

    private Mono<List<ConhecimentoModel>> carregarConhecimentos(Long pessoaId) {
        return pessoaConhecimentoRepository.findByPessoaId(pessoaId)
            .flatMap(pc -> conhecimentoRepository.findById(pc.getConhecimentoId()))
            .collectList();
    }

    private Mono<Void> salvarVinculos(Long pessoaId, List<ConhecimentoModel> conhecimentos) {
        return Flux.fromIterable(conhecimentos)
            .flatMap(c -> pessoaConhecimentoRepository.save(
                new PessoaConhecimentoModel(pessoaId, c.getId())))
            .then();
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
