package br.webmobi.dadospessoais.exception;

import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ConstraintViolationException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleConstraintViolation(
            ConstraintViolationException ex) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY,
            ex.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining("; ")));
        detail.setTitle("Erro de validação");
        detail.setProperty("timestamp", Instant.now());
        return Mono.just(ResponseEntity.unprocessableEntity().body(detail));
    }

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleRecursoNaoEncontrado(
            RecursoNaoEncontradoException ex) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        detail.setTitle("Recurso não encontrado");
        detail.setProperty("timestamp", Instant.now());
        return Mono.just(ResponseEntity.status(HttpStatus.NOT_FOUND).body(detail));
    }

    @ExceptionHandler(RegraNegocioException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleRegraNegocio(
            RegraNegocioException ex) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        detail.setTitle("Erro de negócio");
        detail.setProperty("timestamp", Instant.now());
        return Mono.just(ResponseEntity.unprocessableEntity().body(detail));
    }

    @ExceptionHandler(ConflitoException.class)
    public Mono<ResponseEntity<ProblemDetail>> handleConflito(
            ConflitoException ex) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        detail.setTitle("Conflito");
        detail.setProperty("timestamp", Instant.now());
        return Mono.just(ResponseEntity.status(HttpStatus.CONFLICT).body(detail));
    }

    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<ProblemDetail>> handleGeneral(Exception ex) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
            "Erro interno do servidor");
        detail.setTitle("Erro interno");
        detail.setProperty("timestamp", Instant.now());
        return Mono.just(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(detail));
    }
}
