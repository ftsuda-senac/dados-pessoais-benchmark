package br.webmobi.dadospessoais.service;

import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import br.webmobi.dadospessoais.entity.Conhecimento;
import br.webmobi.dadospessoais.entity.Pessoa;
import br.webmobi.dadospessoais.exception.ConflitoException;
import br.webmobi.dadospessoais.exception.RecursoNaoEncontradoException;
import br.webmobi.dadospessoais.exception.RegraNegocioException;
import br.webmobi.dadospessoais.repository.ConhecimentoJpaRepository;
import br.webmobi.dadospessoais.repository.PessoaJpaRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import reactor.test.StepVerifier;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PessoaServiceTest {

    @Mock
    PessoaJpaRepository pessoaRepository;

    @Mock
    ConhecimentoJpaRepository conhecimentoRepository;

    @Mock
    PlatformTransactionManager transactionManager;

    PessoaService service;

    private static final Conhecimento CONHECIMENTO = new Conhecimento(1L, "Java");
    private static final LocalDate DATA_NASC = LocalDate.of(1990, 1, 1);

    @BeforeEach
    void setup() {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
            .thenReturn(mock(TransactionStatus.class));
        service = new PessoaServiceJpaImpl(pessoaRepository, conhecimentoRepository, transactionManager);
    }

    private PessoaRequestDTO requestDTO() {
        return new PessoaRequestDTO("joao", "João Silva", DATA_NASC,
            "joao@example.com", null, "secret", List.of(1L));
    }

    private PessoaUpdateDTO updateDTO() {
        return new PessoaUpdateDTO("João Atualizado", DATA_NASC,
            "joao@example.com", null, List.of(1L));
    }

    private Pessoa pessoaSalva() {
        var p = new Pessoa();
        p.setUsername("joao");
        p.setNomeCompleto("João Silva");
        p.setDataNascimento(DATA_NASC);
        p.setEmail("joao@example.com");
        p.setSenha("secret");
        p.setConhecimentos(Set.of(CONHECIMENTO));
        return p;
    }

    @Test
    void criar_usernameJaExiste_lanceConflitoException() {
        when(pessoaRepository.existsByUsername("joao")).thenReturn(true);

        StepVerifier.create(service.criar(requestDTO()))
            .expectErrorSatisfies(e -> {
                assertThat(e).isInstanceOf(ConflitoException.class);
                assertThat(e.getMessage()).contains("username");
            })
            .verify();
    }

    @Test
    void criar_emailJaExiste_lanceConflitoException() {
        when(pessoaRepository.existsByUsername("joao")).thenReturn(false);
        when(pessoaRepository.existsByEmail("joao@example.com")).thenReturn(true);

        StepVerifier.create(service.criar(requestDTO()))
            .expectErrorSatisfies(e -> {
                assertThat(e).isInstanceOf(ConflitoException.class);
                assertThat(e.getMessage()).contains("email");
            })
            .verify();
    }

    @Test
    void criar_conhecimentoNaoExiste_lanceRegraNegocioException() {
        when(pessoaRepository.existsByUsername("joao")).thenReturn(false);
        when(pessoaRepository.existsByEmail("joao@example.com")).thenReturn(false);
        when(conhecimentoRepository.findById(1L)).thenReturn(Optional.empty());

        StepVerifier.create(service.criar(requestDTO()))
            .expectErrorSatisfies(e -> assertThat(e).isInstanceOf(RegraNegocioException.class))
            .verify();
    }

    @Test
    void criar_dadosValidos_retornaDTOCorreto() {
        when(pessoaRepository.existsByUsername("joao")).thenReturn(false);
        when(pessoaRepository.existsByEmail("joao@example.com")).thenReturn(false);
        when(conhecimentoRepository.findById(1L)).thenReturn(Optional.of(CONHECIMENTO));
        when(pessoaRepository.save(any())).thenReturn(pessoaSalva());

        StepVerifier.create(service.criar(requestDTO()))
            .assertNext(dto -> {
                assertThat(dto.username()).isEqualTo("joao");
                assertThat(dto.nomeCompleto()).isEqualTo("João Silva");
                assertThat(dto.conhecimentos()).hasSize(1);
            })
            .verifyComplete();
    }

    @Test
    void buscarPorId_naoExiste_lanceRecursoNaoEncontrado() {
        when(pessoaRepository.findById(99L)).thenReturn(Optional.empty());

        StepVerifier.create(service.buscarPorId(99L))
            .expectErrorSatisfies(e -> assertThat(e).isInstanceOf(RecursoNaoEncontradoException.class))
            .verify();
    }

    @Test
    void atualizar_naoExiste_lanceRecursoNaoEncontrado() {
        when(pessoaRepository.findById(99L)).thenReturn(Optional.empty());

        StepVerifier.create(service.atualizar(99L, updateDTO()))
            .expectErrorSatisfies(e -> assertThat(e).isInstanceOf(RecursoNaoEncontradoException.class))
            .verify();
    }

    @Test
    void atualizar_emailEmUso_lanceConflitoException() {
        when(pessoaRepository.findById(1L)).thenReturn(Optional.of(pessoaSalva()));
        when(pessoaRepository.existsByEmailAndIdNot("joao@example.com", 1L)).thenReturn(true);

        StepVerifier.create(service.atualizar(1L, updateDTO()))
            .expectErrorSatisfies(e -> {
                assertThat(e).isInstanceOf(ConflitoException.class);
                assertThat(e.getMessage()).contains("email");
            })
            .verify();
    }

    @Test
    void deletar_naoExiste_lanceRecursoNaoEncontrado() {
        when(pessoaRepository.findById(99L)).thenReturn(Optional.empty());

        StepVerifier.create(service.deletar(99L))
            .expectErrorSatisfies(e -> assertThat(e).isInstanceOf(RecursoNaoEncontradoException.class))
            .verify();
    }

    @Test
    void pessoaRequestDTO_dataNascimentoFutura_falhaValidacao() {
        Validator validator;
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            validator = factory.getValidator();
        }
        var dto = new PessoaRequestDTO("u", "N", LocalDate.now().plusDays(1),
            "e@e.com", null, "s", List.of(1L));
        var violations = validator.validate(dto);
        assertThat(violations).isNotEmpty();
    }
}
