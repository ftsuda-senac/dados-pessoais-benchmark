package br.webmobi.dadospessoais.exception

import jakarta.validation.ConstraintViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.time.Instant

@RestControllerAdvice
class GlobalExceptionHandler {

    // Lançada pelo @Valid/@Validated no PessoaService quando as anotações Bean Validation falham.
    // Diferente de WebExchangeBindException (que vem de @Valid no controller), esta é síncrona
    // e lançada antes do Mono ser construído, sendo capturada corretamente pelo WebFlux.
    @ExceptionHandler(ConstraintViolationException::class)
    fun handleConstraintViolation(ex: ConstraintViolationException): ResponseEntity<ProblemDetail> {
        val mensagens = ex.constraintViolations.joinToString("; ") { it.message }
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
            .body(problemDetail(HttpStatus.UNPROCESSABLE_ENTITY, "Dados inválidos", mensagens))
    }

    @ExceptionHandler(RecursoNaoEncontradoException::class)
    fun handleRecursoNaoEncontrado(ex: RecursoNaoEncontradoException): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(problemDetail(HttpStatus.NOT_FOUND, "Recurso não encontrado", ex.message))

    @ExceptionHandler(RegraNegocioException::class)
    fun handleRegraNegocio(ex: RegraNegocioException): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
            .body(problemDetail(HttpStatus.UNPROCESSABLE_ENTITY, "Regra de negócio violada", ex.message))

    @ExceptionHandler(ConflitoException::class)
    fun handleConflito(ex: ConflitoException): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(HttpStatus.CONFLICT)
            .body(problemDetail(HttpStatus.CONFLICT, "Conflito", ex.message))

    @ExceptionHandler(Exception::class)
    fun handleGeneric(ex: Exception): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(problemDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno", ex.message))

    private fun problemDetail(status: HttpStatus, title: String, detail: String?): ProblemDetail {
        val problem = ProblemDetail.forStatusAndDetail(status, detail ?: "Erro inesperado")
        problem.title = title
        problem.setProperty("timestamp", Instant.now().toString())
        return problem
    }
}
