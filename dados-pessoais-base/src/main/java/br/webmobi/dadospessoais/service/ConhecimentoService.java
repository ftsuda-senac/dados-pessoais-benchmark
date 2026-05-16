package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;

import java.util.List;

public interface ConhecimentoService {
    List<ConhecimentoResponseDTO> listarTodos();
}
