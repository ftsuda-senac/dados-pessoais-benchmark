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
import jakarta.validation.Valid;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.HashSet;
import java.util.List;

@Service
@Validated
public class PessoaServiceImpl implements PessoaService {

    private final PessoaRepository pessoaRepository;
    private final ConhecimentoRepository conhecimentoRepository;

    public PessoaServiceImpl(PessoaRepository pessoaRepository,
                             ConhecimentoRepository conhecimentoRepository) {
        this.pessoaRepository = pessoaRepository;
        this.conhecimentoRepository = conhecimentoRepository;
    }

    @Override
    @Transactional
    public PessoaResponseDTO criar(@Valid PessoaRequestDTO dto) {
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
    }

    @Override
    @Transactional(readOnly = true)
    public List<PessoaResponseDTO> listarTodos() {
        return pessoaRepository.findAll().stream()
            .map(this::toResponseDTO)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PessoaResponseDTO buscarPorId(Long id) {
        return pessoaRepository.findById(id)
            .map(this::toResponseDTO)
            .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id));
    }

    @Override
    @Transactional
    public PessoaResponseDTO atualizar(Long id, @Valid PessoaUpdateDTO dto) {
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
    }

    @Override
    @Transactional
    public void deletar(Long id) {
        pessoaRepository.findById(id)
            .orElseThrow(() -> new RecursoNaoEncontradoException("Pessoa não encontrada: id=" + id));
        pessoaRepository.deleteById(id);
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
