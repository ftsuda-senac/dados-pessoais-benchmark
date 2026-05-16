package br.webmobi.dadospessoais.entity

import jakarta.persistence.*
import java.time.LocalDate

@Entity
@Table(name = "pessoa")
class Pessoa(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,

    @Column(nullable = false, unique = true)
    var username: String = "",

    @Column(nullable = false)
    var nomeCompleto: String = "",

    @Column(nullable = false)
    var dataNascimento: LocalDate = LocalDate.now(),

    @Column(nullable = false, unique = true)
    var email: String = "",

    @Column
    var telefone: String? = null,

    @Column(nullable = false)
    var senha: String = "",

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "pessoa_conhecimento",
        joinColumns = [JoinColumn(name = "pessoa_id")],
        inverseJoinColumns = [JoinColumn(name = "conhecimento_id")]
    )
    var conhecimentos: MutableSet<Conhecimento> = mutableSetOf()
)
