package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import jakarta.validation.Valid;

import java.util.List;

public interface PessoaService {
    PessoaResponseDTO criar(@Valid PessoaRequestDTO dto);
    List<PessoaResponseDTO> listarTodos();
    PessoaResponseDTO buscarPorId(Long id);
    PessoaResponseDTO atualizar(Long id, @Valid PessoaUpdateDTO dto);
    void deletar(Long id);
}
