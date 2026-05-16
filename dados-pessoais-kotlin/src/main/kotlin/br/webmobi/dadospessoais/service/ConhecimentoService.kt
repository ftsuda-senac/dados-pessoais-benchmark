package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO
import reactor.core.publisher.Flux

interface ConhecimentoService {
    fun listarTodos(): Flux<ConhecimentoResponseDTO>
}
