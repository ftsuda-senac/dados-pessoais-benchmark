package br.webmobi.dadospessoais.resource;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.service.ConhecimentoService;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.List;

@Path("/conhecimentos")
@Produces(MediaType.APPLICATION_JSON)
public class ConhecimentoResource {

    @Inject
    ConhecimentoService service;

    @GET
    public Uni<List<ConhecimentoResponseDTO>> listarTodos() {
        return service.listarTodos();
    }
}
