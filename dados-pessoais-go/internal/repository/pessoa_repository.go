package repository

import (
	"context"

	"gorm.io/gorm"

	"dados-pessoais-go/internal/domain"
)

type PessoaRepository interface {
	Save(ctx context.Context, p *domain.Pessoa) error
	FindAll(ctx context.Context) ([]domain.Pessoa, error)
	FindByID(ctx context.Context, id uint) (*domain.Pessoa, error)
	Update(ctx context.Context, p *domain.Pessoa, novosConhecimentos []domain.Conhecimento) error
	Delete(ctx context.Context, id uint) error
	ExistsByUsername(ctx context.Context, username string) (bool, error)
	ExistsByEmail(ctx context.Context, email string) (bool, error)
	ExistsByEmailExcludingID(ctx context.Context, email string, id uint) (bool, error)
}

type pessoaRepository struct {
	db *gorm.DB
}

func NewPessoaRepository(db *gorm.DB) PessoaRepository {
	return &pessoaRepository{db: db}
}

// Save insere uma nova pessoa e cria as entradas na tabela de junção.
// Omit("Conhecimentos.*") evita que GORM tente fazer upsert nos conhecimentos existentes.
func (r *pessoaRepository) Save(ctx context.Context, p *domain.Pessoa) error {
	return r.db.WithContext(ctx).Omit("Conhecimentos.*").Create(p).Error
}

func (r *pessoaRepository) FindAll(ctx context.Context) ([]domain.Pessoa, error) {
	var pessoas []domain.Pessoa
	err := r.db.WithContext(ctx).Preload("Conhecimentos").Find(&pessoas).Error
	return pessoas, err
}

func (r *pessoaRepository) FindByID(ctx context.Context, id uint) (*domain.Pessoa, error) {
	var p domain.Pessoa
	err := r.db.WithContext(ctx).Preload("Conhecimentos").First(&p, id).Error
	if err != nil {
		return nil, err
	}
	return &p, nil
}

func (r *pessoaRepository) Update(ctx context.Context, p *domain.Pessoa, novosConhecimentos []domain.Conhecimento) error {
	return r.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Model(&domain.Pessoa{}).Where("id = ?", p.ID).Updates(map[string]interface{}{
			"nome_completo":   p.NomeCompleto,
			"data_nascimento": p.DataNascimento,
			"email":           p.Email,
			"telefone":        p.Telefone,
		}).Error; err != nil {
			return err
		}
		return tx.Model(p).Association("Conhecimentos").Replace(novosConhecimentos)
	})
}

// Delete remove a pessoa e limpa as entradas na tabela de junção.
func (r *pessoaRepository) Delete(ctx context.Context, id uint) error {
	return r.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		p := &domain.Pessoa{ID: id}
		if err := tx.Model(p).Association("Conhecimentos").Clear(); err != nil {
			return err
		}
		return tx.Delete(p).Error
	})
}

func (r *pessoaRepository) ExistsByUsername(ctx context.Context, username string) (bool, error) {
	var count int64
	err := r.db.WithContext(ctx).Model(&domain.Pessoa{}).Where("username = ?", username).Count(&count).Error
	return count > 0, err
}

func (r *pessoaRepository) ExistsByEmail(ctx context.Context, email string) (bool, error) {
	var count int64
	err := r.db.WithContext(ctx).Model(&domain.Pessoa{}).Where("email = ?", email).Count(&count).Error
	return count > 0, err
}

func (r *pessoaRepository) ExistsByEmailExcludingID(ctx context.Context, email string, id uint) (bool, error) {
	var count int64
	err := r.db.WithContext(ctx).Model(&domain.Pessoa{}).
		Where("email = ? AND id != ?", email, id).Count(&count).Error
	return count > 0, err
}
