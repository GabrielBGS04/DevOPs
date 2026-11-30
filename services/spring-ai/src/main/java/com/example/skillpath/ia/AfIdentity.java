package com.example.skillpath.ia;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Component
final class AfIdentity {
    static final String RECOMENDACOES = "recomendacoes:read";
    static final String PLAN = "agente:plan";
    static final String APPROVE = "agente:authorize";

    record User(String subject, Long alunoId, String bearer) { }

    private final NimbusJwtDecoder decoder;

    AfIdentity(@Value("${af.auth.jwt-secret}") String secret,
               @Value("${af.auth.issuer}") String issuer,
               @Value("${af.auth.audience}") String audience) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32 || secret.isBlank() || secret.equals("skillpath-af-jwt-dev-secret-2026")) {
            decoder = null;
            return;
        }
        decoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(key, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO),
                new JwtClaimValidator<Object>("iss", issuer::equals),
                new JwtClaimValidator<java.util.List<String>>("aud",
                        values -> values != null && values.size() == 1 && values.contains(audience)),
                new JwtClaimValidator<java.time.Instant>("exp", exp -> exp != null)));
    }

    User authenticate(String bearer, String scope) {
        if (decoder == null) {
            throw new ApiException(503, "IDENTIDADE_INDISPONIVEL", "Identidade AF não configurada");
        }
        if (bearer == null || !bearer.startsWith("Bearer ") || bearer.length() > 8192) {
            throw invalid();
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(bearer.substring(7));
        } catch (JwtException | IllegalArgumentException exception) {
            throw invalid();
        }
        Object subject = jwt.getClaims().get("sub");
        if (!(subject instanceof String sub) || sub.isBlank() || sub.length() > 255) {
            throw invalid();
        }
        Object id = jwt.getClaims().get("alunoId");
        if (!((id instanceof Long || id instanceof Integer) && validId(((Number) id).longValue()))) {
            throw new ApiException(403, "ALUNO_NAO_AUTORIZADO", "Não há vínculo autorizado com um aluno");
        }
        Object scopes = jwt.getClaims().get("scope");
        if (!(scopes instanceof String values) || !Arrays.asList(values.strip().split("\\s+")).contains(scope)) {
            throw new ApiException(403, "ESCOPO_INSUFICIENTE", "Escopo insuficiente");
        }
        return new User(sub, ((Number) id).longValue(), bearer);
    }

    static boolean validId(Long id) {
        return id != null && id > 0 && id <= Contrato.MAX_ID;
    }

    private static ApiException invalid() {
        return new ApiException(401, "TOKEN_INVALIDO", "Credencial Bearer ausente, inválida ou expirada");
    }
}
