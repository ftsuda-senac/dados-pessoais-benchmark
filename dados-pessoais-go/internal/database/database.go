package database

import (
	"log"

	"gorm.io/driver/postgres"
	"gorm.io/gorm"
	"gorm.io/gorm/logger"

	"dados-pessoais-go/internal/domain"
)

func Connect(dsn string) (*gorm.DB, error) {
	db, err := gorm.Open(postgres.Open(dsn), &gorm.Config{
		Logger: logger.Default.LogMode(logger.Info),
	})
	if err != nil {
		return nil, err
	}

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
