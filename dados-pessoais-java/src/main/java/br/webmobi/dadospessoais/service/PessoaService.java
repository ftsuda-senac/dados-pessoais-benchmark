package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import jakarta.validation.Valid;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface PessoaService {
    Mono<PessoaResponseDTO> criar(@Valid PessoaRequestDTO dto);
    Flux<PessoaResponseDTO> listarTodos();
    Mono<PessoaResponseDTO> buscarPorId(Long id);
    Mono<PessoaResponseDTO> atualizar(Long id, @Valid PessoaUpdateDTO dto);
    Mono<Void> deletar(Long id);
}
