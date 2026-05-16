package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import reactor.core.publisher.Flux;

public interface ConhecimentoService {
    Flux<ConhecimentoResponseDTO> listarTodos();
}
