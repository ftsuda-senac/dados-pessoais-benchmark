package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.PessoaRequestDTO
import br.webmobi.dadospessoais.dto.PessoaResponseDTO
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO
import jakarta.validation.Valid
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

interface PessoaService {
    fun criar(@Valid dto: PessoaRequestDTO): Mono<PessoaResponseDTO>
    fun listarTodos(): Flux<PessoaResponseDTO>
    fun buscarPorId(id: Long): Mono<PessoaResponseDTO>
    fun atualizar(id: Long, @Valid dto: PessoaUpdateDTO): Mono<PessoaResponseDTO>
    fun deletar(id: Long): Mono<Void>
}
