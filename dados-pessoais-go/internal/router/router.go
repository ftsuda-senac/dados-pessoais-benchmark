package router

import (
	"net/http"

	"github.com/gin-gonic/gin"
	swaggerFiles "github.com/swaggo/files"
	ginSwagger "github.com/swaggo/gin-swagger"

	"dados-pessoais-go/internal/handler"
)

func Setup(pessoaHandler *handler.PessoaHandler, conhecimentoHandler *handler.ConhecimentoHandler) *gin.Engine {
	r := gin.New()
	r.Use(gin.Recovery(), gin.Logger())

	r.GET("/health", func(c *gin.Context) {
		c.JSON(http.StatusOK, gin.H{"status": "ok"})
	})

	r.GET("/swagger/*any", ginSwagger.WrapHandler(swaggerFiles.Handler))

	r.GET("/conhecimentos", conhecimentoHandler.Listar)

	pessoas := r.Group("/pessoas")
	{
		pessoas.POST("", pessoaHandler.Criar)
		pessoas.GET("", pessoaHandler.Listar)
		pessoas.GET("/:id", pessoaHandler.BuscarPorID)
		pessoas.PUT("/:id", pessoaHandler.Atualizar)
		pessoas.DELETE("/:id", pessoaHandler.Deletar)
	}

	return r
}
