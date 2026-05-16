package br.webmobi.dadospessoais.controller

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO
import br.webmobi.dadospessoais.service.ConhecimentoService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Flux

@RestController
@RequestMapping("/conhecimentos")
class ConhecimentoController(private val conhecimentoService: ConhecimentoService) {

    @GetMapping
    fun listarTodos(): Flux<ConhecimentoResponseDTO> = conhecimentoService.listarTodos()
}
