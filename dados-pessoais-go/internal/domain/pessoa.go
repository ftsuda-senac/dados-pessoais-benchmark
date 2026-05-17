package domain

import "time"

type Pessoa struct {
	ID             uint           `gorm:"primaryKey;autoIncrement"`
	Username       string         `gorm:"uniqueIndex;not null"`
	NomeCompleto   string         `gorm:"not null"`
	DataNascimento time.Time      `gorm:"type:date;not null"`
	Email          string         `gorm:"uniqueIndex;not null"`
	Telefone       *string
	Senha          string         `gorm:"not null"`
	Conhecimentos  []Conhecimento `gorm:"many2many:pessoa_conhecimento;constraint:OnDelete:CASCADE"`
}
