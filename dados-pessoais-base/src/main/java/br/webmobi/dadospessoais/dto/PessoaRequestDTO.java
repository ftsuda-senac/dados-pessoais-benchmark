package br.webmobi.dadospessoais.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;

import java.time.LocalDate;
import java.util.List;

public record PessoaRequestDTO(
    @NotBlank String username,
    @NotBlank String nomeCompleto,
    @NotNull @PastOrPresent LocalDate dataNascimento,
    @NotBlank @Email String email,
    String telefone,
    @NotBlank String senha,
    @NotEmpty List<Long> conhecimentoIds
) {}
