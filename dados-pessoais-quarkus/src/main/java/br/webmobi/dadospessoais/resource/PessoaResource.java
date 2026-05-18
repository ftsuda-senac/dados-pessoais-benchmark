package br.webmobi.dadospessoais.resource;

import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import br.webmobi.dadospessoais.service.PessoaService;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;

@Path("/pessoas")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PessoaResource {

    @Inject
    PessoaService service;

    @POST
    public Uni<Response> criar(@Valid PessoaRequestDTO dto) {
        return service.criar(dto)
            .map(result -> Response.status(Response.Status.CREATED).entity(result).build());
    }

    @GET
    public Uni<List<PessoaResponseDTO>> listarTodos() {
        return service.listarTodos();
    }

    @GET
    @Path("/{id}")
    public Uni<PessoaResponseDTO> buscarPorId(@PathParam("id") Long id) {
        return service.buscarPorId(id);
    }

    @PUT
    @Path("/{id}")
    public Uni<PessoaResponseDTO> atualizar(@PathParam("id") Long id, @Valid PessoaUpdateDTO dto) {
        return service.atualizar(id, dto);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> deletar(@PathParam("id") Long id) {
        return service.deletar(id)
            .map(v -> Response.noContent().build());
    }
}
