package br.webmobi.dadospessoais.entity

import jakarta.persistence.*

@Entity
@Table(name = "conhecimento")
class Conhecimento(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,

    @Column(nullable = false, unique = true)
    var nome: String = ""
)
