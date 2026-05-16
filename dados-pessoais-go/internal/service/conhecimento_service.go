package service

import (
	"context"

	"dados-pessoais-go/internal/dto"
	"dados-pessoais-go/internal/repository"
)

type ConhecimentoService interface {
	Listar(ctx context.Context) ([]dto.ConhecimentoResponseDTO, error)
}

type conhecimentoService struct {
	repo repository.ConhecimentoRepository
}

func NewConhecimentoService(repo repository.ConhecimentoRepository) ConhecimentoService {
	return &conhecimentoService{repo: repo}
}

func (s *conhecimentoService) Listar(ctx context.Context) ([]dto.ConhecimentoResponseDTO, error) {
	conhecimentos, err := s.repo.FindAll(ctx)
	if err != nil {
		return nil, err
	}
	result := make([]dto.ConhecimentoResponseDTO, len(conhecimentos))
	for i, c := range conhecimentos {
		result[i] = dto.ConhecimentoResponseDTO{ID: c.ID, Nome: c.Nome}
	}
	return result, nil
}
