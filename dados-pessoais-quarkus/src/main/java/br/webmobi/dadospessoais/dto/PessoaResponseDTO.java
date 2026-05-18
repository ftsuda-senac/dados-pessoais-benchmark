package br.webmobi.dadospessoais.dto;

import java.time.LocalDate;
import java.util.List;

public record PessoaResponseDTO(
    Long id,
    String username,
    String nomeCompleto,
    LocalDate dataNascimento,
    String email,
    String telefone,
    List<ConhecimentoResponseDTO> conhecimentos
) {}
