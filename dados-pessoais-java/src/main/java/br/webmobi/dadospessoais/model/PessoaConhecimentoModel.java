package br.webmobi.dadospessoais.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("pessoa_conhecimento")
public class PessoaConhecimentoModel {

    @Id
    private Long id;
    private Long pessoaId;
    private Long conhecimentoId;

    public PessoaConhecimentoModel() {}

    public PessoaConhecimentoModel(Long pessoaId, Long conhecimentoId) {
        this.pessoaId = pessoaId;
        this.conhecimentoId = conhecimentoId;
    }

    public PessoaConhecimentoModel(Long id, Long pessoaId, Long conhecimentoId) {
        this.id = id;
        this.pessoaId = pessoaId;
        this.conhecimentoId = conhecimentoId;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPessoaId() { return pessoaId; }
    public void setPessoaId(Long pessoaId) { this.pessoaId = pessoaId; }
    public Long getConhecimentoId() { return conhecimentoId; }
    public void setConhecimentoId(Long conhecimentoId) { this.conhecimentoId = conhecimentoId; }
}
