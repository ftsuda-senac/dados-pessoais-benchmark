package repository

import (
	"context"
	"time"

	"gorm.io/gorm"

	"dados-pessoais-go/internal/domain"
)

type PessoaRepository interface {
	Save(ctx context.Context, p *domain.Pessoa) error
	FindAll(ctx context.Context) ([]domain.Pessoa, error)
	FindByID(ctx context.Context, id uint) (*domain.Pessoa, error)
	Update(ctx context.Context, p *domain.Pessoa, novosConhecimentos []domain.Conhecimento) error
	Delete(ctx context.Context, id uint) error
	ExistsByID(ctx context.Context, id uint) (bool, error)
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

// pessoaRow é o tipo de scan para as queries JOIN que retornam uma linha por
// combinação (pessoa, conhecimento). c_id = nil indica LEFT JOIN sem vínculo.
type pessoaRow struct {
	ID             uint    `gorm:"column:id"`
	Username       string  `gorm:"column:username"`
	NomeCompleto   string  `gorm:"column:nome_completo"`
	DataNascimento string  `gorm:"column:data_nascimento"`
	Email          string  `gorm:"column:email"`
	Telefone       *string `gorm:"column:telefone"`
	Senha          string  `gorm:"column:senha"`
	CID            *uint   `gorm:"column:c_id"`
	CNome          *string `gorm:"column:c_nome"`
}

// Única query com LEFT JOIN substitui o Preload de 2 queries (SELECT pessoa +
// SELECT conhecimentos IN). ORDER BY p.id é obrigatório para aggregatePessoas.
const sqlListarPessoas = `
SELECT p.id, p.username, p.nome_completo, p.data_nascimento,
       p.email, p.telefone, p.senha,
       c.id AS c_id, c.nome AS c_nome
FROM pessoas p
LEFT JOIN pessoa_conhecimento pc ON pc.pessoa_id = p.id
LEFT JOIN conhecimentos c ON c.id = pc.conhecimento_id
ORDER BY p.id`

const sqlBuscarPessoa = `
SELECT p.id, p.username, p.nome_completo, p.data_nascimento,
       p.email, p.telefone, p.senha,
       c.id AS c_id, c.nome AS c_nome
FROM pessoas p
LEFT JOIN pessoa_conhecimento pc ON pc.pessoa_id = p.id
LEFT JOIN conhecimentos c ON c.id = pc.conhecimento_id
WHERE p.id = ?`

// Save insere uma nova pessoa e cria as entradas na tabela de junção.
// Omit("Conhecimentos.*") evita que GORM tente fazer upsert nos conhecimentos existentes.
func (r *pessoaRepository) Save(ctx context.Context, p *domain.Pessoa) error {
	return r.db.WithContext(ctx).Omit("Conhecimentos.*").Create(p).Error
}

func (r *pessoaRepository) FindAll(ctx context.Context) ([]domain.Pessoa, error) {
	var rows []pessoaRow
	if err := r.db.WithContext(ctx).Raw(sqlListarPessoas).Scan(&rows).Error; err != nil {
		return nil, err
	}
	return aggregatePessoas(rows), nil
}

func (r *pessoaRepository) FindByID(ctx context.Context, id uint) (*domain.Pessoa, error) {
	var rows []pessoaRow
	if err := r.db.WithContext(ctx).Raw(sqlBuscarPessoa, id).Scan(&rows).Error; err != nil {
		return nil, err
	}
	if len(rows) == 0 {
		return nil, gorm.ErrRecordNotFound
	}
	pessoas := aggregatePessoas(rows)
	return &pessoas[0], nil
}

func (r *pessoaRepository) Update(ctx context.Context, p *domain.Pessoa, novosConhecimentos []domain.Conhecimento) error {
	return r.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Model(&domain.Pessoa{}).Where("id = ?", p.ID).Updates(map[string]any{
			"nome_completo":   p.NomeCompleto,
			"data_nascimento": p.DataNascimento,
			"email":           p.Email,
			"telefone":        p.Telefone,
		}).Error; err != nil {
			return err
		}
		// DELETE + INSERT explícito evita o SELECT implícito gerado por Association.Replace.
		if err := tx.Exec("DELETE FROM pessoa_conhecimento WHERE pessoa_id = ?", p.ID).Error; err != nil {
			return err
		}
		if len(novosConhecimentos) == 0 {
			return nil
		}
		vinculos := make([]map[string]any, len(novosConhecimentos))
		for i, c := range novosConhecimentos {
			vinculos[i] = map[string]any{"pessoa_id": p.ID, "conhecimento_id": c.ID}
		}
		return tx.Table("pessoa_conhecimento").Create(vinculos).Error
	})
}

// Delete remove a pessoa. A FK com ON DELETE CASCADE (definida no tag do domain)
// garante que os registros em pessoa_conhecimento sejam removidos automaticamente.
func (r *pessoaRepository) Delete(ctx context.Context, id uint) error {
	return r.db.WithContext(ctx).Delete(&domain.Pessoa{}, id).Error
}

func (r *pessoaRepository) ExistsByID(ctx context.Context, id uint) (bool, error) {
	var count int64
	err := r.db.WithContext(ctx).Model(&domain.Pessoa{}).Where("id = ?", id).Count(&count).Error
	return count > 0, err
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

// aggregatePessoas converte as linhas do JOIN numa slice de Pessoa com Conhecimentos
// preenchidos. Requer que as linhas estejam ordenadas por pessoa.id (ORDER BY p.id).
func aggregatePessoas(rows []pessoaRow) []domain.Pessoa {
	if len(rows) == 0 {
		return []domain.Pessoa{}
	}
	pessoas := make([]domain.Pessoa, 0, len(rows))
	var current *domain.Pessoa
	for i := range rows {
		row := &rows[i]
		if current == nil || current.ID != row.ID {
			if current != nil {
				pessoas = append(pessoas, *current)
			}
			p := domain.Pessoa{
				ID:            row.ID,
				Username:      row.Username,
				NomeCompleto:  row.NomeCompleto,
				Email:         row.Email,
				Telefone:      row.Telefone,
				Senha:         row.Senha,
				Conhecimentos: make([]domain.Conhecimento, 0),
			}
			// pgx retorna DATE como string "YYYY-MM-DD" ao escanear em campo string.
			if t, err := time.Parse("2006-01-02", row.DataNascimento); err == nil {
				p.DataNascimento = t
			}
			current = &p
		}
		if row.CID != nil {
			current.Conhecimentos = append(current.Conhecimentos, domain.Conhecimento{
				ID:   *row.CID,
				Nome: *row.CNome,
			})
		}
	}
	if current != nil {
		pessoas = append(pessoas, *current)
	}
	return pessoas
}
