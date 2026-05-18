package br.webmobi.dadospessoais.exception;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

@ApplicationScoped
public class GlobalExceptionMapper {

    @ServerExceptionMapper
    public Response handleRecursoNaoEncontrado(RecursoNaoEncontradoException ex) {
        return problemResponse(404, "Recurso não encontrado", ex.getMessage());
    }

    @ServerExceptionMapper
    public Response handleConflito(ConflitoException ex) {
        return problemResponse(409, "Conflito", ex.getMessage());
    }

    @ServerExceptionMapper
    public Response handleRegraNegocio(RegraNegocioException ex) {
        return problemResponse(422, "Erro de negócio", ex.getMessage());
    }

    @ServerExceptionMapper
    public Response handleConstraintViolation(ConstraintViolationException ex) {
        var detail = ex.getConstraintViolations().stream()
            .map(v -> v.getPropertyPath() + ": " + v.getMessage())
            .collect(Collectors.joining("; "));
        return problemResponse(422, "Erro de validação", detail);
    }

    @ServerExceptionMapper
    public Response handleGeneral(Exception ex) {
        return problemResponse(500, "Erro interno", "Erro interno do servidor");
    }

    private Response problemResponse(int status, String title, String detail) {
        var body = Map.of(
            "title", title,
            "status", status,
            "detail", detail,
            "timestamp", Instant.now().toString()
        );
        return Response.status(status)
            .type("application/problem+json")
            .entity(body)
            .build();
    }
}
