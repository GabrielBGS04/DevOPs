package com.example.skillpath.ia;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static com.example.skillpath.ia.Contrato.*;
import static org.assertj.core.api.Assertions.*;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ActionServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T14:00:00Z");
    private static final AfIdentity.User OWNER = new AfIdentity.User("aluno-7", 7L, "Bearer token");
    private final CorePort core = mock(CorePort.class);
    private EmbeddedDatabase database;
    private JdbcTemplate jdbc;
    private ActionService service;

    @BeforeEach
    void setUp() {
        database = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true).build();
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(database);
        jdbc = new JdbcTemplate(database);
        service = serviceAt(NOW);
    }

    @AfterEach
    void closeDatabase() {
        database.shutdown();
    }

    @Test
    void protegeTitularVersaoChaveEDecisao() {
        var action = propose();
        assertThatThrownBy(() -> service.decide(new AfIdentity.User("outro", 7L, "Bearer token"),
                action.acaoId(), "abc", new PedidoDecisao("AUTORIZAR", 1), "req"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(404));
        assertCode("VERSAO_CONFLITANTE", () -> decide(action, "abc", "AUTORIZAR", 2));
        assertCode("IDEMPOTENCIA_INVALIDA", () -> decide(action, "a b", "AUTORIZAR", 1));
        assertThat(decide(action, "abc", "RECUSAR", 1).status()).isEqualTo("RECUSADA");
        assertThat(decide(action, "abc", "RECUSAR", 1).status()).isEqualTo("RECUSADA");
        assertCode("IDEMPOTENCIA_CONFLITANTE", () -> decide(action, "abc", "AUTORIZAR", 1));
        assertCode("DECISAO_CONFLITANTE", () -> decide(action, "nova", "RECUSAR", 1));
        assertThat(jdbc.queryForObject("select decidido_em from ia_acao", Long.class)).isEqualTo(NOW.getEpochSecond());
        verifyNoInteractions(core);
    }

    @Test
    void preservaAprovacaoAposFalhaERetomaComAChaveOriginal() {
        var action = propose();
        var metaId = UUID.randomUUID();
        when(core.execute(any(), any(), any())).thenThrow(new ApiException(503, "CORE_INDISPONIVEL", "Core"))
                .thenReturn(new Resultado(metaId));
        assertCode("CORE_INDISPONIVEL", () -> decide(action, "abc", "AUTORIZAR", 1));
        assertThat(jdbc.queryForObject("select status from ia_acao", String.class)).isEqualTo("AUTORIZADA");
        service = serviceAt(NOW.plusSeconds(1));
        assertThat(decide(action, "abc", "AUTORIZAR", 1).resultado().metaId()).isEqualTo(metaId);
        assertThat(decide(action, "abc", "AUTORIZAR", 1).resultado().metaId()).isEqualTo(metaId);
        verify(core, times(2)).execute(eq(OWNER), eq(new Efeito(action.acaoId(), 1, 7L, META,
                new Parametros(12L), action.expiraEm())), eq("req"));
    }

    @Test
    void rejeitaAcaoVencidaSemExecutar() {
        var action = propose();
        service = serviceAt(action.expiraEm());
        assertCode("ACAO_EXPIRADA", () -> decide(action, "abc", "AUTORIZAR", 1));
        verifyNoInteractions(core);
    }

    private Proposta propose() {
        var action = service.propose(OWNER, 12L).acoes().get(0);
        assertThat(action.status()).isEqualTo("PENDENTE_AUTORIZACAO");
        verifyNoInteractions(core);
        return action;
    }

    private ActionService serviceAt(Instant now) {
        return new ActionService(jdbc, core, Clock.fixed(now, ZoneOffset.UTC));
    }

    private Decidida decide(Proposta action, String key, String decision, int version) {
        return service.decide(OWNER, action.acaoId(), key, new PedidoDecisao(decision, version), "req");
    }

    private static void assertCode(String code, ThrowingCallable function) {
        assertThatThrownBy(function).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
