package handler

import (
	"net/http"

	"github.com/gin-gonic/gin"

	"dados-pessoais-go/internal/service"
)

type ConhecimentoHandler struct {
	svc service.ConhecimentoService
}

func NewConhecimentoHandler(svc service.ConhecimentoService) *ConhecimentoHandler {
	return &ConhecimentoHandler{svc: svc}
}

// Listar godoc
// @Summary      Lista todos os conhecimentos
// @Description  Retorna a lista de todos os conhecimentos cadastrados
// @Tags         conhecimentos
// @Produce      json
// @Success      200  {array}   dto.ConhecimentoResponseDTO
// @Failure      500  {object}  apperror.ProblemDetail
// @Router       /conhecimentos [get]
func (h *ConhecimentoHandler) Listar(c *gin.Context) {
	result, err := h.svc.Listar(c.Request.Context())
	if err != nil {
		writeError(c, err)
		return
	}
	c.JSON(http.StatusOK, result)
}
