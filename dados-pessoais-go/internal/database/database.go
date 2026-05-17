package database

import (
	"log"
	"time"

	"gorm.io/driver/postgres"
	"gorm.io/gorm"
	"gorm.io/gorm/logger"

	"dados-pessoais-go/internal/domain"
)

// Connect abre a conexão, configura o pool e executa migrações.
// verbose=false desativa o log de SQL (usar em produção / GIN_MODE=release).
func Connect(dsn string, verbose bool) (*gorm.DB, error) {
	logLevel := logger.Silent
	if verbose {
		logLevel = logger.Info
	}

	db, err := gorm.Open(postgres.Open(dsn), &gorm.Config{
		Logger: logger.Default.LogMode(logLevel),
	})
	if err != nil {
		return nil, err
	}

	sqlDB, err := db.DB()
	if err != nil {
		return nil, err
	}
	sqlDB.SetMaxOpenConns(20)
	sqlDB.SetMaxIdleConns(10)
	sqlDB.SetConnMaxLifetime(5 * time.Minute)

	if err := db.AutoMigrate(&domain.Conhecimento{}, &domain.Pessoa{}); err != nil {
		return nil, err
	}

	seed(db)
	return db, nil
}

func seed(db *gorm.DB) {
	skills := []string{"Java", "Kotlin", "Python", "JavaScript", "TypeScript"}
	for _, nome := range skills {
		db.FirstOrCreate(&domain.Conhecimento{}, domain.Conhecimento{Nome: nome})
	}
	log.Println("seed concluído")
}
