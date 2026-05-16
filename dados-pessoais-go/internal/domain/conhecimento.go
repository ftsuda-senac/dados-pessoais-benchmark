package domain

type Conhecimento struct {
	ID   uint   `gorm:"primaryKey;autoIncrement"`
	Nome string `gorm:"uniqueIndex;not null"`
}
