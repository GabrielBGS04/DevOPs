package com.example.devops.af.ia;

import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.AfAuthService;
import com.example.devops.curso.application.CursoService;
import com.example.devops.domain.Aluno;
import com.example.devops.domain.Plano;
import com.example.devops.repository.AlunoRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import javax.crypto.Mac;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AfIaProtecoesTest {
    private static final String TECNICO = "fixture-credencial-tecnica-para-integracao";
    private static final String APROVACAO = "fixture-chave-para-aprovacao-de-estudos";
    private static final long ALUNO = 7L;
    private static final String TITULAR = "aluno-7";
    private static final AfIaService.Comando COMANDO =
            new AfIaService.Comando(UUID.randomUUID(), 1, ALUNO, 12, Instant.now().plusSeconds(3600));

    @Test
    void configuracaoIncompletaFechaAcessoAContextoEAutorizacao() {
        var auth = mock(AfAuthService.class);
        var semTecnico = new AfIaCredenciais(auth, " ".repeat(40), APROVACAO);
        var semAprovacao = new AfIaCredenciais(auth, TECNICO, "");
        assertThatThrownBy(() -> semTecnico.autenticar("Bearer token", TECNICO, "agente:plan"))
                .isInstanceOfSatisfying(AfApiException.class, exception -> assertThat(exception.getStatus()).isEqualTo(503));
        assertThatThrownBy(() -> semAprovacao.validarAutorizacao(TITULAR, COMANDO, "assinatura"))
                .isInstanceOfSatisfying(AfApiException.class, exception -> assertThat(exception.getStatus()).isEqualTo(503));
        verifyNoInteractions(auth);
    }

    @Test
    void falhaDoProvedorCriptograficoInterrompeAValidacao() {
        var credenciais = new AfIaCredenciais(mock(AfAuthService.class), TECNICO, APROVACAO);
        try (var digest = mockStatic(MessageDigest.class)) {
            digest.when(() -> MessageDigest.getInstance("SHA-256")).thenThrow(new NoSuchAlgorithmException("fixture"));
            assertThatThrownBy(() -> credenciais.validarAutorizacao(TITULAR, COMANDO, "assinatura"))
                    .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(NoSuchAlgorithmException.class);
        }
        try (var mac = mockStatic(Mac.class)) {
            mac.when(() -> Mac.getInstance("HmacSHA256")).thenThrow(new NoSuchAlgorithmException("fixture"));
            assertThatThrownBy(() -> credenciais.validarAutorizacao(TITULAR, COMANDO, "assinatura"))
                    .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(NoSuchAlgorithmException.class);
        }
    }

    @Test
    void usaRegistroConfirmadoQuandoOutraTransacaoGanhaEPropagaFalhaSemRegistro() {
        var alunos = mock(AlunoRepository.class);
        var cursos = mock(CursoService.class);
        var metas = mock(MetaEstudoRepository.class);
        var transacao = mock(PlatformTransactionManager.class);
        when(transacao.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(alunos.buscarParaRegistrarMeta(ALUNO)).thenReturn(Optional.of(new Aluno("Aluno teste", Plano.BASICO)));
        var gravada = new MetaEstudo(COMANDO, TITULAR, "assinatura", Instant.now());
        when(metas.findByAcaoId(COMANDO.acaoId())).thenReturn(Optional.empty(), Optional.of(gravada),
                Optional.empty(), Optional.empty());
        var falha = new DataIntegrityViolationException("Conflito de unicidade simulado");
        when(metas.saveAndFlush(any())).thenThrow(falha);
        var servico = new AfIaService(alunos, cursos, metas, transacao);

        assertThat(servico.registrarMeta(TITULAR, COMANDO, "assinatura").metaId()).isEqualTo(gravada.metaId());
        assertThatThrownBy(() -> servico.registrarMeta(TITULAR, COMANDO, "assinatura")).isSameAs(falha);
    }

    @Test
    void mesmaIdentidadeComAlunoDiferenteNaoAcessaMetaPreexistente() {
        var alunos = mock(AlunoRepository.class);
        var metas = mock(MetaEstudoRepository.class);
        var transacao = mock(PlatformTransactionManager.class);
        when(transacao.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(alunos.buscarParaRegistrarMeta(ALUNO + 1)).thenReturn(Optional.of(new Aluno("Aluno teste", Plano.BASICO)));
        when(metas.findByAcaoId(COMANDO.acaoId()))
                .thenReturn(Optional.of(new MetaEstudo(COMANDO, TITULAR, "assinatura", Instant.now())));
        var servico = new AfIaService(alunos, mock(CursoService.class), metas, transacao);
        var outro = new AfIaService.Comando(COMANDO.acaoId(), 1, ALUNO + 1, 12, COMANDO.expiraEm());
        assertThatThrownBy(() -> servico.registrarMeta(TITULAR, outro, "assinatura"))
                .isInstanceOfSatisfying(AfApiException.class, exception -> assertThat(exception.getStatus()).isEqualTo(403));
        verify(metas, never()).saveAndFlush(any());
    }
}
