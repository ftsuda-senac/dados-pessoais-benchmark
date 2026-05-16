package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO
import br.webmobi.dadospessoais.repository.ConhecimentoR2dbcRepository
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux

@Service
@Profile("r2dbc")
class ConhecimentoServiceR2dbcImpl(
    private val conhecimentoRepository: ConhecimentoR2dbcRepository
) : ConhecimentoService {

    override fun listarTodos(): Flux<ConhecimentoResponseDTO> =
        conhecimentoRepository.findAll()
            .map { ConhecimentoResponseDTO(id = it.id!!, nome = it.nome) }
}
