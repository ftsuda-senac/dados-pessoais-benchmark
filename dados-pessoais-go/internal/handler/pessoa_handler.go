package handler

import (
	"net/http"
	"strconv"

	"github.com/gin-gonic/gin"

	"dados-pessoais-go/internal/dto"
	"dados-pessoais-go/internal/service"
)

type PessoaHandler struct {
	svc service.PessoaService
}

func NewPessoaHandler(svc service.PessoaService) *PessoaHandler {
	return &PessoaHandler{svc: svc}
}

// Criar godoc
// @Summary      Cria uma pessoa
// @Description  Cria uma nova pessoa com seus conhecimentos
// @Tags         pessoas
// @Accept       json
// @Produce      json
// @Param        body  body      dto.PessoaRequestDTO  true  "Dados da pessoa"
// @Success      201   {object}  dto.PessoaResponseDTO
// @Failure      400   {object}  apperror.ProblemDetail
// @Failure      409   {object}  apperror.ProblemDetail
// @Failure      422   {object}  apperror.ProblemDetail
// @Router       /pessoas [post]
func (h *PessoaHandler) Criar(c *gin.Context) {
	var req dto.PessoaRequestDTO
	if err := c.ShouldBindJSON(&req); err != nil {
		writeBadRequest(c, err.Error())
		return
	}
	result, err := h.svc.Criar(c.Request.Context(), req)
	if err != nil {
		writeError(c, err)
		return
	}
	c.JSON(http.StatusCreated, result)
}

// Listar godoc
// @Summary      Lista todas as pessoas
// @Description  Retorna a lista de todas as pessoas cadastradas com seus conhecimentos
// @Tags         pessoas
// @Produce      json
// @Success      200  {array}   dto.PessoaResponseDTO
// @Failure      500  {object}  apperror.ProblemDetail
// @Router       /pessoas [get]
func (h *PessoaHandler) Listar(c *gin.Context) {
	result, err := h.svc.Listar(c.Request.Context())
	if err != nil {
		writeError(c, err)
		return
	}
	c.JSON(http.StatusOK, result)
}

// BuscarPorID godoc
// @Summary      Busca pessoa por ID
// @Description  Retorna uma pessoa pelo seu identificador único
// @Tags         pessoas
// @Produce      json
// @Param        id   path      int  true  "ID da pessoa"
// @Success      200  {object}  dto.PessoaResponseDTO
// @Failure      404  {object}  apperror.ProblemDetail
// @Router       /pessoas/{id} [get]
func (h *PessoaHandler) BuscarPorID(c *gin.Context) {
	id, err := parseID(c)
	if err != nil {
		writeBadRequest(c, "id deve ser um número inteiro positivo")
		return
	}
	result, err := h.svc.BuscarPorID(c.Request.Context(), id)
	if err != nil {
		writeError(c, err)
		return
	}
	c.JSON(http.StatusOK, result)
}

// Atualizar godoc
// @Summary      Atualiza uma pessoa
// @Description  Atualiza os dados de uma pessoa (exceto username e senha)
// @Tags         pessoas
// @Accept       json
// @Produce      json
// @Param        id    path      int                  true  "ID da pessoa"
// @Param        body  body      dto.PessoaUpdateDTO  true  "Dados para atualização"
// @Success      200   {object}  dto.PessoaResponseDTO
// @Failure      400   {object}  apperror.ProblemDetail
// @Failure      404   {object}  apperror.ProblemDetail
// @Failure      409   {object}  apperror.ProblemDetail
// @Failure      422   {object}  apperror.ProblemDetail
// @Router       /pessoas/{id} [put]
func (h *PessoaHandler) Atualizar(c *gin.Context) {
	id, err := parseID(c)
	if err != nil {
		writeBadRequest(c, "id deve ser um número inteiro positivo")
		return
	}
	var req dto.PessoaUpdateDTO
	if err := c.ShouldBindJSON(&req); err != nil {
		writeBadRequest(c, err.Error())
		return
	}
	result, err := h.svc.Atualizar(c.Request.Context(), id, req)
	if err != nil {
		writeError(c, err)
		return
	}
	c.JSON(http.StatusOK, result)
}

// Deletar godoc
// @Summary      Remove uma pessoa
// @Description  Remove uma pessoa pelo seu identificador único
// @Tags         pessoas
// @Param        id   path  int  true  "ID da pessoa"
// @Success      204
// @Failure      404  {object}  apperror.ProblemDetail
// @Router       /pessoas/{id} [delete]
func (h *PessoaHandler) Deletar(c *gin.Context) {
	id, err := parseID(c)
	if err != nil {
		writeBadRequest(c, "id deve ser um número inteiro positivo")
		return
	}
	if err := h.svc.Deletar(c.Request.Context(), id); err != nil {
		writeError(c, err)
		return
	}
	c.Status(http.StatusNoContent)
}

func parseID(c *gin.Context) (uint, error) {
	id, err := strconv.ParseUint(c.Param("id"), 10, 64)
	return uint(id), err
}
