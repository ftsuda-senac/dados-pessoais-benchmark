package dto

// PessoaRequestDTO representa o payload de criação de pessoa.
// dataNascimento deve estar no formato YYYY-MM-DD.
type PessoaRequestDTO struct {
	Username        string  `json:"username" binding:"required"`
	NomeCompleto    string  `json:"nomeCompleto" binding:"required"`
	DataNascimento  string  `json:"dataNascimento" binding:"required"`
	Email           string  `json:"email" binding:"required,email"`
	Telefone        *string `json:"telefone"`
	Senha           string  `json:"senha" binding:"required"`
	ConhecimentoIds []uint  `json:"conhecimentoIds" binding:"required,min=1"`
}

// PessoaUpdateDTO representa o payload de atualização de pessoa (sem username e senha).
type PessoaUpdateDTO struct {
	NomeCompleto    string  `json:"nomeCompleto" binding:"required"`
	DataNascimento  string  `json:"dataNascimento" binding:"required"`
	Email           string  `json:"email" binding:"required,email"`
	Telefone        *string `json:"telefone"`
	ConhecimentoIds []uint  `json:"conhecimentoIds" binding:"required,min=1"`
}

type PessoaResponseDTO struct {
	ID             uint                      `json:"id"`
	Username       string                    `json:"username"`
	NomeCompleto   string                    `json:"nomeCompleto"`
	DataNascimento string                    `json:"dataNascimento"`
	Email          string                    `json:"email"`
	Telefone       *string                   `json:"telefone,omitempty"`
	Conhecimentos  []ConhecimentoResponseDTO `json:"conhecimentos"`
}

type ConhecimentoResponseDTO struct {
	ID   uint   `json:"id"`
	Nome string `json:"nome"`
}
