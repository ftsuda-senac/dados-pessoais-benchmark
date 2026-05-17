// @title           Dados Pessoais API
// @version         1.0
// @description     API para gerenciamento de dados pessoais e conhecimentos
// @host            localhost:8080
// @BasePath        /
package main

import (
	"context"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/gin-gonic/gin"

	_ "dados-pessoais-go/docs"
	"dados-pessoais-go/internal/config"
	"dados-pessoais-go/internal/database"
	"dados-pessoais-go/internal/handler"
	"dados-pessoais-go/internal/repository"
	"dados-pessoais-go/internal/router"
	"dados-pessoais-go/internal/service"
)

func main() {
	cfg := config.Load()
	gin.SetMode(cfg.GinMode)

	db, err := database.Connect(cfg.DatabaseURL, cfg.GinMode != "release")
	if err != nil {
		log.Fatalf("falha ao conectar ao banco: %v", err)
	}

	pessoaRepo := repository.NewPessoaRepository(db)
	conhecimentoRepo := repository.NewConhecimentoRepository(db)

	pessoaSvc := service.NewPessoaService(pessoaRepo, conhecimentoRepo)
	conhecimentoSvc := service.NewConhecimentoService(conhecimentoRepo)

	pessoaHandler := handler.NewPessoaHandler(pessoaSvc)
	conhecimentoHandler := handler.NewConhecimentoHandler(conhecimentoSvc)

	r := router.Setup(pessoaHandler, conhecimentoHandler)

	srv := &http.Server{
		Addr:    ":" + cfg.Port,
		Handler: r,
	}

	go func() {
		log.Printf("servidor iniciado na porta %s", cfg.Port)
		if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			log.Fatalf("erro ao iniciar servidor: %v", err)
		}
	}()

	quit := make(chan os.Signal, 1)
	signal.Notify(quit, syscall.SIGINT, syscall.SIGTERM)
	<-quit
	log.Println("desligando servidor...")

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	if err := srv.Shutdown(ctx); err != nil {
		log.Fatalf("erro ao desligar servidor: %v", err)
	}
	log.Println("servidor desligado")
}
