package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.repository.ConhecimentoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class ConhecimentoServiceImpl implements ConhecimentoService {

    private final ConhecimentoRepository repo;

    public ConhecimentoServiceImpl(ConhecimentoRepository repo) {
        this.repo = repo;
    }

    @Override
    public List<ConhecimentoResponseDTO> listarTodos() {
        return repo.findAll().stream()
            .map(c -> new ConhecimentoResponseDTO(c.getId(), c.getNome()))
            .toList();
    }
}
