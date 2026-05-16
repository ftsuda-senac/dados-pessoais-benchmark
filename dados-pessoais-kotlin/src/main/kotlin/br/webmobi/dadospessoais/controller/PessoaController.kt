package br.webmobi.dadospessoais.controller

import br.webmobi.dadospessoais.dto.PessoaRequestDTO
import br.webmobi.dadospessoais.dto.PessoaResponseDTO
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO
import br.webmobi.dadospessoais.service.PessoaService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

@RestController
@RequestMapping("/pessoas")
class PessoaController(private val pessoaService: PessoaService) {

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun criar(@RequestBody dto: PessoaRequestDTO): Mono<PessoaResponseDTO> =
        pessoaService.criar(dto)

    @GetMapping
    fun listarTodos(): Flux<PessoaResponseDTO> =
        pessoaService.listarTodos()

    @GetMapping("/{id}")
    fun buscarPorId(@PathVariable id: Long): Mono<PessoaResponseDTO> =
        pessoaService.buscarPorId(id)

    @PutMapping("/{id}")
    fun atualizar(@PathVariable id: Long, @RequestBody dto: PessoaUpdateDTO): Mono<PessoaResponseDTO> =
        pessoaService.atualizar(id, dto)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deletar(@PathVariable id: Long): Mono<Void> =
        pessoaService.deletar(id)
}
