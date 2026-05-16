package repository

import (
	"context"

	"gorm.io/gorm"

	"dados-pessoais-go/internal/domain"
)

type ConhecimentoRepository interface {
	FindAll(ctx context.Context) ([]domain.Conhecimento, error)
	FindByIDs(ctx context.Context, ids []uint) ([]domain.Conhecimento, error)
}

type conhecimentoRepository struct {
	db *gorm.DB
}

func NewConhecimentoRepository(db *gorm.DB) ConhecimentoRepository {
	return &conhecimentoRepository{db: db}
}

func (r *conhecimentoRepository) FindAll(ctx context.Context) ([]domain.Conhecimento, error) {
	var conhecimentos []domain.Conhecimento
	err := r.db.WithContext(ctx).Find(&conhecimentos).Error
	return conhecimentos, err
}

func (r *conhecimentoRepository) FindByIDs(ctx context.Context, ids []uint) ([]domain.Conhecimento, error) {
	var conhecimentos []domain.Conhecimento
	err := r.db.WithContext(ctx).Where("id IN ?", ids).Find(&conhecimentos).Error
	return conhecimentos, err
}
