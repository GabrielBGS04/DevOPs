package com.example.skillpath.ia;

import com.example.skillpath.ia.AfIdentity.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.example.skillpath.ia.Contrato.*;

@Service
final class ActionService {
    private static final String PENDING = "PENDENTE_AUTORIZACAO";
    private static final String APPROVED = "AUTORIZADA";
    private static final String REFUSED = "RECUSADA";
    private static final String EXECUTED = "EXECUTADA";
    private static final String AUTHORIZE = "AUTORIZAR";
    private static final String REFUSE = "RECUSAR";
    private static final Duration VALIDITY = Duration.ofMinutes(15);
    private static final Pattern KEY = Pattern.compile("[!-~]{1,128}");

    private record Action(UUID id, int version, Long student, Long course, String status, Instant expires,
                          String key, String decision, UUID metaId) {
        Efeito effect() {
            return new Efeito(id, version, student, META, new Parametros(course), expires);
        }

        Decidida result() {
            return new Decidida(id, status, metaId == null ? null : new Resultado(metaId));
        }
    }

    private final JdbcTemplate jdbc;
    private final CorePort core;
    private final Clock clock;

    ActionService(JdbcTemplate jdbc, CorePort core, Clock clock) {
        this.jdbc = jdbc;
        this.core = core;
        this.clock = clock;
    }

    Plano propose(User user, Long course) {
        UUID plan = UUID.randomUUID();
        if (course == null) {
            return new Plano(plan, List.of());
        }
        UUID id = UUID.randomUUID();
        long now = clock.instant().getEpochSecond();
        long expires = now + VALIDITY.toSeconds();
        jdbc.update("""
                insert into ia_acao
                    (acao_id, plano_id, titular, aluno_id, curso_id, versao, criado_em, expira_em, status)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, plan, user.subject(), user.alunoId(), course, 1, now, expires, PENDING);
        return new Plano(plan, List.of(new Proposta(id, 1, META, new Parametros(course),
                EFEITO, PENDING, Instant.ofEpochSecond(expires))));
    }

    Decidida decide(User user, UUID id, String key, PedidoDecisao request, String requestId) {
        validate(key, request);
        Action action = load(user, id);
        if (PENDING.equals(action.status())) {
            if (action.version() != request.versao()) {
                throw conflict("VERSAO_CONFLITANTE", "A versão não corresponde à proposta");
            }
            long now = clock.instant().getEpochSecond();
            if (now >= action.expires().getEpochSecond()) {
                throw conflict("ACAO_EXPIRADA", "A proposta expirou. Solicite um novo plano");
            }
            String state = AUTHORIZE.equals(request.decisao()) ? APPROVED : REFUSED;
            jdbc.update("""
                    update ia_acao set status = ?, chave = ?, decisao = ?, decidido_em = ?
                    where acao_id = ? and status = ? and versao = ? and expira_em > ?
                    """, state, key, request.decisao(), now, id, PENDING, action.version(), now);
            action = load(user, id);
        }
        if (!Objects.equals(action.key(), key)) {
            throw conflict("DECISAO_CONFLITANTE", "A proposta já foi decidida com outra chave");
        }
        if (!Objects.equals(action.decision(), request.decisao()) || action.version() != request.versao()) {
            throw conflict("IDEMPOTENCIA_CONFLITANTE", "A chave já identifica outra decisão");
        }
        if (!APPROVED.equals(action.status())) {
            return action.result();
        }

        // A aprovação já foi confirmada no banco. O Core deduplica chamadas concorrentes e retentativas.
        Resultado result = core.execute(user, action.effect(), requestId);
        jdbc.update("""
                update ia_acao set status = ?, meta_id = ?, executado_em = ?
                where acao_id = ? and status = ?
                """, EXECUTED, result.metaId(), clock.instant().getEpochSecond(), id, APPROVED);
        return load(user, id).result();
    }

    private Action load(User user, UUID id) {
        return jdbc.query("""
                select acao_id, versao, aluno_id, curso_id, status, expira_em, chave, decisao, meta_id
                from ia_acao where acao_id = ? and titular = ? and aluno_id = ?
                """, (rs, row) -> fromRow(rs), id, user.subject(), user.alunoId()).stream().findFirst()
                .orElseThrow(() -> new ApiException(404, "ACAO_NAO_ENCONTRADA", "Ação não encontrada"));
    }

    private static Action fromRow(ResultSet rs) throws SQLException {
        return new Action(rs.getObject("acao_id", UUID.class), rs.getInt("versao"), rs.getLong("aluno_id"),
                rs.getLong("curso_id"), rs.getString("status"), Instant.ofEpochSecond(rs.getLong("expira_em")),
                rs.getString("chave"), rs.getString("decisao"), rs.getObject("meta_id", UUID.class));
    }

    private static void validate(String key, PedidoDecisao request) {
        if (key == null || request.versao() == null || request.decisao() == null) {
            throw new ApiException(400, "DECISAO_INCOMPLETA", "Informe decisão, versão e Idempotency-Key");
        }
        if (!KEY.matcher(key).matches()) {
            throw new ApiException(422, "IDEMPOTENCIA_INVALIDA", "Idempotency-Key exige 1 a 128 caracteres ASCII visíveis");
        }
        if (request.versao() <= 0 || !(AUTHORIZE.equals(request.decisao()) || REFUSE.equals(request.decisao()))) {
            throw new ApiException(422, "DECISAO_INVALIDA", "Informe uma versão positiva e uma decisão válida");
        }
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(409, code, message);
    }
}
