package handler

import (
	"net/http"

	"github.com/gin-gonic/gin"

	"dados-pessoais-go/internal/apperror"
)

const problemJSON = "application/problem+json; charset=utf-8"

func writeError(c *gin.Context, err error) {
	var status int
	var problem apperror.ProblemDetail

	switch e := err.(type) {
	case *apperror.NotFoundError:
		status = http.StatusNotFound
		problem = apperror.NewProblemDetail(status, "Not Found", e.Message)
	case *apperror.ConflictError:
		status = http.StatusConflict
		problem = apperror.NewProblemDetail(status, "Conflict", e.Message)
	case *apperror.BusinessError:
		status = http.StatusUnprocessableEntity
		problem = apperror.NewProblemDetail(status, "Unprocessable Entity", e.Message)
	default:
		status = http.StatusInternalServerError
		problem = apperror.NewProblemDetail(status, "Internal Server Error", "erro interno do servidor")
	}

	c.Data(status, problemJSON, problem.Marshal())
}

func writeBadRequest(c *gin.Context, detail string) {
	p := apperror.NewProblemDetail(http.StatusBadRequest, "Bad Request", detail)
	c.Data(http.StatusBadRequest, problemJSON, p.Marshal())
}
