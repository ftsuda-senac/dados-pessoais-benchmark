package br.webmobi.dadospessoais.service

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO
import br.webmobi.dadospessoais.repository.ConhecimentoJpaRepository
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

@Service
@Profile("!r2dbc")
class ConhecimentoServiceJpaImpl(private val conhecimentoRepository: ConhecimentoJpaRepository) : ConhecimentoService {

    override fun listarTodos(): Flux<ConhecimentoResponseDTO> =
        Mono.fromCallable { conhecimentoRepository.findAll() }
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany { Flux.fromIterable(it) }
            .map { ConhecimentoResponseDTO(id = it.id, nome = it.nome) }
}
