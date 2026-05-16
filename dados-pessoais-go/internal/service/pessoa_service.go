package service

import (
	"context"
	"errors"
	"fmt"
	"time"

	"gorm.io/gorm"

	"dados-pessoais-go/internal/apperror"
	"dados-pessoais-go/internal/domain"
	"dados-pessoais-go/internal/dto"
	"dados-pessoais-go/internal/repository"
)

type PessoaService interface {
	Criar(ctx context.Context, req dto.PessoaRequestDTO) (*dto.PessoaResponseDTO, error)
	Listar(ctx context.Context) ([]dto.PessoaResponseDTO, error)
	BuscarPorID(ctx context.Context, id uint) (*dto.PessoaResponseDTO, error)
	Atualizar(ctx context.Context, id uint, req dto.PessoaUpdateDTO) (*dto.PessoaResponseDTO, error)
	Deletar(ctx context.Context, id uint) error
}

type pessoaService struct {
	pessoaRepo       repository.PessoaRepository
	conhecimentoRepo repository.ConhecimentoRepository
}

func NewPessoaService(pessoaRepo repository.PessoaRepository, conhecimentoRepo repository.ConhecimentoRepository) PessoaService {
	return &pessoaService{pessoaRepo: pessoaRepo, conhecimentoRepo: conhecimentoRepo}
}

func (s *pessoaService) Criar(ctx context.Context, req dto.PessoaRequestDTO) (*dto.PessoaResponseDTO, error) {
	existe, err := s.pessoaRepo.ExistsByUsername(ctx, req.Username)
	if err != nil {
		return nil, err
	}
	if existe {
		return nil, &apperror.ConflictError{Message: fmt.Sprintf("username '%s' já está em uso", req.Username)}
	}

	existeEmail, err := s.pessoaRepo.ExistsByEmail(ctx, req.Email)
	if err != nil {
		return nil, err
	}
	if existeEmail {
		return nil, &apperror.ConflictError{Message: fmt.Sprintf("email '%s' já está em uso", req.Email)}
	}

	dataNasc, err := parseDate(req.DataNascimento)
	if err != nil {
		return nil, &apperror.BusinessError{Message: "dataNascimento inválida, use o formato YYYY-MM-DD"}
	}
	if dataNasc.After(time.Now()) {
		return nil, &apperror.BusinessError{Message: "dataNascimento não pode ser uma data futura"}
	}

	conhecimentos, err := s.conhecimentoRepo.FindByIDs(ctx, req.ConhecimentoIds)
	if err != nil {
		return nil, err
	}
	if len(conhecimentos) != len(req.ConhecimentoIds) {
		return nil, &apperror.BusinessError{Message: "um ou mais conhecimentoIds não foram encontrados"}
	}

	p := &domain.Pessoa{
		Username:       req.Username,
		NomeCompleto:   req.NomeCompleto,
		DataNascimento: dataNasc,
		Email:          req.Email,
		Telefone:       req.Telefone,
		Senha:          req.Senha,
		Conhecimentos:  conhecimentos,
	}

	if err := s.pessoaRepo.Save(ctx, p); err != nil {
		return nil, err
	}
	return toResponseDTO(p), nil
}

func (s *pessoaService) Listar(ctx context.Context) ([]dto.PessoaResponseDTO, error) {
	pessoas, err := s.pessoaRepo.FindAll(ctx)
	if err != nil {
		return nil, err
	}
	result := make([]dto.PessoaResponseDTO, len(pessoas))
	for i := range pessoas {
		result[i] = *toResponseDTO(&pessoas[i])
	}
	return result, nil
}

func (s *pessoaService) BuscarPorID(ctx context.Context, id uint) (*dto.PessoaResponseDTO, error) {
	p, err := s.pessoaRepo.FindByID(ctx, id)
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			return nil, &apperror.NotFoundError{Message: fmt.Sprintf("pessoa com id %d não encontrada", id)}
		}
		return nil, err
	}
	return toResponseDTO(p), nil
}

func (s *pessoaService) Atualizar(ctx context.Context, id uint, req dto.PessoaUpdateDTO) (*dto.PessoaResponseDTO, error) {
	p, err := s.pessoaRepo.FindByID(ctx, id)
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			return nil, &apperror.NotFoundError{Message: fmt.Sprintf("pessoa com id %d não encontrada", id)}
		}
		return nil, err
	}

	existeEmail, err := s.pessoaRepo.ExistsByEmailExcludingID(ctx, req.Email, id)
	if err != nil {
		return nil, err
	}
	if existeEmail {
		return nil, &apperror.ConflictError{Message: fmt.Sprintf("email '%s' já está em uso", req.Email)}
	}

	dataNasc, err := parseDate(req.DataNascimento)
	if err != nil {
		return nil, &apperror.BusinessError{Message: "dataNascimento inválida, use o formato YYYY-MM-DD"}
	}
	if dataNasc.After(time.Now()) {
		return nil, &apperror.BusinessError{Message: "dataNascimento não pode ser uma data futura"}
	}

	conhecimentos, err := s.conhecimentoRepo.FindByIDs(ctx, req.ConhecimentoIds)
	if err != nil {
		return nil, err
	}
	if len(conhecimentos) != len(req.ConhecimentoIds) {
		return nil, &apperror.BusinessError{Message: "um ou mais conhecimentoIds não foram encontrados"}
	}

	p.NomeCompleto = req.NomeCompleto
	p.DataNascimento = dataNasc
	p.Email = req.Email
	p.Telefone = req.Telefone

	if err := s.pessoaRepo.Update(ctx, p, conhecimentos); err != nil {
		return nil, err
	}

	p.Conhecimentos = conhecimentos
	return toResponseDTO(p), nil
}

func (s *pessoaService) Deletar(ctx context.Context, id uint) error {
	_, err := s.pessoaRepo.FindByID(ctx, id)
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			return &apperror.NotFoundError{Message: fmt.Sprintf("pessoa com id %d não encontrada", id)}
		}
		return err
	}
	return s.pessoaRepo.Delete(ctx, id)
}

func parseDate(s string) (time.Time, error) {
	return time.Parse("2006-01-02", s)
}

func toResponseDTO(p *domain.Pessoa) *dto.PessoaResponseDTO {
	cs := make([]dto.ConhecimentoResponseDTO, len(p.Conhecimentos))
	for i, c := range p.Conhecimentos {
		cs[i] = dto.ConhecimentoResponseDTO{ID: c.ID, Nome: c.Nome}
	}
	return &dto.PessoaResponseDTO{
		ID:             p.ID,
		Username:       p.Username,
		NomeCompleto:   p.NomeCompleto,
		DataNascimento: p.DataNascimento.Format("2006-01-02"),
		Email:          p.Email,
		Telefone:       p.Telefone,
		Conhecimentos:  cs,
	}
}
