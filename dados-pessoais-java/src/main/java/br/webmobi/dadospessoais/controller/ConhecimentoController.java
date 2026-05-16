package br.webmobi.dadospessoais.controller;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.service.ConhecimentoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/conhecimentos")
public class ConhecimentoController {

    private final ConhecimentoService service;

    public ConhecimentoController(ConhecimentoService service) {
        this.service = service;
    }

    @GetMapping
    public Flux<ConhecimentoResponseDTO> listarTodos() {
        return service.listarTodos();
    }
}
