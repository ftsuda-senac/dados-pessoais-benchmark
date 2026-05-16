package br.webmobi.dadospessoais.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("conhecimento")
public class ConhecimentoModel {

    @Id
    private Long id;
    private String nome;

    public ConhecimentoModel() {}

    public ConhecimentoModel(Long id, String nome) {
        this.id = id;
        this.nome = nome;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
}
