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
import br.webmobi.dadospessoais.repository.ConhecimentoJpaRepository;
import br.webmobi.dadospessoais.repository.PessoaJpaRepository;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.annotation.Validated;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.HashSet;
import java.util.List;

@Service
@Profile("!r2dbc")
@Validated
public class PessoaServiceJpaImpl implements PessoaService {

    private final PessoaJpaRepository pessoaRepository;
    private final ConhecimentoJpaRepository conhecimentoRepository;
    private final TransactionTemplate transactionTemplate;

    public PessoaServiceJpaImpl(PessoaJpaRepository pessoaRepository,
                                ConhecimentoJpaRepository conhecimentoRepository,
                                PlatformTransactionManager transactionManager) {
        this.pessoaRepository = pessoaRepository;
        this.conhecimentoRepository = conhecimentoRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto) {
        return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            if (pessoaRepository.existsByUsername(dto.username().trim()))
                throw new ConflitoException("username '" + dto.username() + "' já está em uso");
            if (pessoaRepository.existsByEmail(dto.email().trim()))
                throw new ConflitoException("email '" + dto.email() + "' já está em uso");
            var conhecimentos = buscarConhecimentos(dto.conhecimentoIds());
            var pessoa = new Pessoa();
            pessoa.setUsername(dto.username().trim());
            pessoa.setNomeCompleto(dto.nomeCompleto().trim());
            pessoa.setDataNascimento(dto.dataNascimento());
            pessoa.setEmail(dto.email().trim());
            pessoa.setTelefone(dto.telefone() != null ? dto.telefone().trim() : null);
            pessoa.setSenha(dto.senha());
            pessoa.setConhecimentos(new HashSet<>(conhecimentos));
            return toResponseDTO(pessoaRepository.save(pessoa));
        })).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Flux<PessoaResponseDTO> listarTodos() {
        return Mono.fromCallable(() -> pessoaRepository.findAll())
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany(Flux::fromIterable)
            .map(this::toResponseDTO);
    }

    @Override
    public Mono<PessoaResponseDTO> buscarPorId(Long id) {
        return Mono.fromCallable(() ->
            pessoaRepository.findById(id)
                .map(this::toResponseDTO)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id))
        ).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<PessoaResponseDTO> atualizar(Long id, @Valid PessoaUpdateDTO dto) {
        return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            var pessoa = pessoaRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id));
            if (pessoaRepository.existsByEmailAndIdNot(dto.email().trim(), id))
                throw new ConflitoException("email '" + dto.email() + "' já está em uso");
            var conhecimentos = buscarConhecimentos(dto.conhecimentoIds());
            pessoa.setNomeCompleto(dto.nomeCompleto().trim());
            pessoa.setDataNascimento(dto.dataNascimento());
            pessoa.setEmail(dto.email().trim());
            pessoa.setTelefone(dto.telefone() != null ? dto.telefone().trim() : null);
            pessoa.setConhecimentos(new HashSet<>(conhecimentos));
            return toResponseDTO(pessoaRepository.save(pessoa));
        })).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public Mono<Void> deletar(Long id) {
        return Mono.fromCallable(() -> transactionTemplate.execute(status -> {
            pessoaRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id));
            pessoaRepository.deleteById(id);
            return true;
        })).subscribeOn(Schedulers.boundedElastic()).then();
    }

    private List<Conhecimento> buscarConhecimentos(List<Long> ids) {
        return ids.stream()
            .map(id -> conhecimentoRepository.findById(id)
                .orElseThrow(() -> new RegraNegocioException("Conhecimento não encontrado: id=" + id)))
            .toList();
    }

    private PessoaResponseDTO toResponseDTO(Pessoa pessoa) {
        var conhecimentos = pessoa.getConhecimentos().stream()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
            .toList();
        return new PessoaResponseDTO(
            pessoa.getId(), pessoa.getUsername(), pessoa.getNomeCompleto(),
            pessoa.getDataNascimento(), pessoa.getEmail(), pessoa.getTelefone(), conhecimentos);
    }
}
