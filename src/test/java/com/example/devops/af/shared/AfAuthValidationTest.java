package com.example.devops.af.shared;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AfAuthValidationTest {
    private static final String SECRET = "fixture-assinatura-de-jwt-somente-teste";
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final AfAuthService auth = new AfAuthService(SECRET, "skillpath-af", "skillpath-api", mapper);

    @Test
    void rejeitaConfiguracaoAusenteChavePublicaOuEmBranco() {
        for (String secret : List.of("", "skillpath-af-jwt-dev-secret-2026", " ".repeat(40))) {
            var broken = new AfAuthService(secret, "skillpath-af", "skillpath-api", mapper);
            assertCode("AUTENTICACAO_INDISPONIVEL", () -> broken.emitirToken("aluno", 1L, List.of(), 60));
        }
    }

    @Test
    void exigeAlgoritmoAssinadoEIdPositivoExato() {
        assertCode("TOKEN_INVALIDO", () -> auth.autenticar(token("none", "7")));
        for (String aluno : List.of("\"7\"", "7.5", "null", "0", "9007199254740992", "9223372036854775809")) {
            assertCode("CLAIMS_INVALIDAS", () -> auth.autenticar(token("HS256", aluno)));
        }
    }

    private String token(String alg, String aluno) {
        var base64 = Base64.getUrlEncoder().withoutPadding();
        String header = "{\"alg\":\"" + alg + "\"}";
        String claims = """
                {"iss":"skillpath-af","aud":"skillpath-api","sub":"aluno",
                 "exp":%d,"scope":"agente:plan","alunoId":%s}
                """.formatted(Instant.now().plusSeconds(600).getEpochSecond(), aluno);
        String input = base64.encodeToString(header.getBytes(StandardCharsets.UTF_8)) + "."
                + base64.encodeToString(claims.getBytes(StandardCharsets.UTF_8));
        return "Bearer " + input + "." + base64.encodeToString(auth.hmac(input, "HmacSHA256"));
    }

    private static void assertCode(String code, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AfApiException.class,
                exception -> org.assertj.core.api.Assertions.assertThat(exception.getCode()).isEqualTo(code));
    }
}
