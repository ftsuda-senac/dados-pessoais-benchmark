package config

import (
	"log"
	"os"
)

type Config struct {
	Port        string
	DatabaseURL string
	GinMode     string
}

func Load() Config {
	dbURL := os.Getenv("DATABASE_URL")
	if dbURL == "" {
		log.Fatal("variável de ambiente DATABASE_URL é obrigatória")
	}
	return Config{
		Port:        getEnv("PORT", "8080"),
		DatabaseURL: dbURL,
		GinMode:     getEnv("GIN_MODE", "debug"),
	}
}

func getEnv(key, defaultVal string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return defaultVal
}
