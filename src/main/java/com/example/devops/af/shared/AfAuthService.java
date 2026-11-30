package com.example.devops.af.shared;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AfAuthService {
    public static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    private static final String CHAVE_DEMONSTRATIVA_PUBLICA = "skillpath-af-jwt-dev-secret-2026";

    public record Principal(String sub, Long alunoId, List<String> scopes) {
        public boolean hasScope(String scope) {
            return scopes.contains(scope);
        }
    }

    private final byte[] secretBytes;
    private final boolean configurado;
    private final String expectedIssuer;
    private final String expectedAudience;
    private final JsonMapper mapper;
    private final ObjectReader tokenReader;

    public AfAuthService(
            @Value("${af.auth.jwt-secret:}") String secret,
            @Value("${af.auth.issuer:skillpath-af}") String expectedIssuer,
            @Value("${af.auth.audience:skillpath-api}") String expectedAudience,
            JsonMapper mapper) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.configurado = secretBytes.length >= 32 && !secret.isBlank() && !CHAVE_DEMONSTRATIVA_PUBLICA.equals(secret);
        this.expectedIssuer = expectedIssuer;
        this.expectedAudience = expectedAudience;
        this.mapper = mapper;
        this.tokenReader = mapper.reader().with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public Principal autenticar(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            throw new AfApiException(401, "NAO_AUTENTICADO", "Credencial Bearer ausente ou inválida");
        }
        String token = authorizationHeader.substring(7).trim();
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new AfApiException(401, "TOKEN_INVALIDO", "Formato de token inválido");
        }
        JsonNode header = parseJson(parts[0]);
        if (!"HS256".equals(header.path("alg").stringValue(null))) {
            throw new AfApiException(401, "TOKEN_INVALIDO", "Algoritmo do token inválido");
        }
        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = hmac(signingInput, "HmacSHA256");
        byte[] providedSig = decodeBase64Url(parts[2]);
        if (!MessageDigest.isEqual(expectedSig, providedSig)) {
            throw new AfApiException(401, "ASSINATURA_INVALIDA", "Assinatura do token inválida");
        }

        JsonNode claims = parseJson(parts[1]);
        String iss = claims.path("iss").stringValue(null);
        String aud = claims.path("aud").stringValue(null);
        String sub = claims.path("sub").stringValue("");
        Long exp = asLong(claims.get("exp"));

        if (!expectedIssuer.equals(iss) || !expectedAudience.equals(aud) || sub.isBlank() || exp == null) {
            throw new AfApiException(401, "CLAIMS_INVALIDAS", "Claims obrigatórias ausentes ou inválidas");
        }
        if (Instant.now().getEpochSecond() >= exp) {
            throw new AfApiException(401, "TOKEN_EXPIRADO", "Token expirado");
        }

        Long alunoId = asLong(claims.get("alunoId"));
        if (claims.has("alunoId") && alunoId == null) {
            throw new AfApiException(401, "CLAIMS_INVALIDAS", "Vínculo de aluno inválido");
        }
        List<String> scopes = parseScopes(claims.path("scope").stringValue(""));
        return new Principal(sub, alunoId, scopes);
    }

    public String emitirToken(String sub, Long alunoId, List<String> scopes, long ttlSeconds) {
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        String headerJson = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("iss", expectedIssuer);
        payload.put("aud", expectedAudience);
        payload.put("sub", sub);
        payload.put("exp", exp);
        payload.put("scope", String.join(" ", scopes));
        if (alunoId != null) {
            payload.put("alunoId", alunoId);
        }
        String headerB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
        String payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(mapper.writeValueAsBytes(payload));
        String signingInput = headerB64 + "." + payloadB64;
        String sigB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(signingInput, "HmacSHA256"));
        return signingInput + "." + sigB64;
    }

    public byte[] hmac(String data, String algorithm) {
        if (!configurado) {
            throw new AfApiException(503, "AUTENTICACAO_INDISPONIVEL", "Autenticação AF indisponível");
        }
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(secretBytes, algorithm));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode parseJson(String segment) {
        try {
            return tokenReader.readTree(decodeBase64Url(segment));
        } catch (RuntimeException e) {
            throw new AfApiException(401, "TOKEN_INVALIDO", "Conteúdo do token ilegível");
        }
    }

    private byte[] decodeBase64Url(String value) {
        try {
            return Base64.getUrlDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new AfApiException(401, "TOKEN_INVALIDO", "Codificação Base64 do token inválida");
        }
    }

    private static Long asLong(JsonNode value) {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong()) {
            return null;
        }
        long numero = value.longValue();
        return numero > 0 && numero <= MAX_SAFE_INTEGER ? numero : null;
    }

    private static List<String> parseScopes(String scopes) {
        if (scopes.isBlank()) {
            return List.of();
        }
        return List.of(scopes.trim().split("\\s+"));
    }
}
