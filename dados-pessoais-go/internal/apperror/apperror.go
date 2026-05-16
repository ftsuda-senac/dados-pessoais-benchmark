package apperror

import (
	"encoding/json"
	"time"
)

type NotFoundError struct{ Message string }
type ConflictError struct{ Message string }
type BusinessError struct{ Message string }

func (e *NotFoundError) Error() string { return e.Message }
func (e *ConflictError) Error() string { return e.Message }
func (e *BusinessError) Error() string { return e.Message }

// ProblemDetail é a representação RFC 7807 de erros da API.
type ProblemDetail struct {
	Status    int    `json:"status"`
	Title     string `json:"title"`
	Detail    string `json:"detail"`
	Timestamp string `json:"timestamp"`
}

func NewProblemDetail(status int, title, detail string) ProblemDetail {
	return ProblemDetail{
		Status:    status,
		Title:     title,
		Detail:    detail,
		Timestamp: time.Now().UTC().Format(time.RFC3339),
	}
}

func (p ProblemDetail) Marshal() []byte {
	b, _ := json.Marshal(p)
	return b
}
