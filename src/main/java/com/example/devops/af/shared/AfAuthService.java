package com.example.devops.af.shared;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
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

    public record Principal(String sub, Long alunoId, List<String> scopes) {
        public boolean hasScope(String scope) {
            return scopes.contains(scope);
        }
    }

    private final byte[] secretBytes;
    private final String expectedIssuer;
    private final String expectedAudience;
    private final JsonMapper mapper;

    public AfAuthService(
            @Value("${af.auth.jwt-secret:skillpath-af-jwt-dev-secret-2026}") String secret,
            @Value("${af.auth.issuer:skillpath-af}") String expectedIssuer,
            @Value("${af.auth.audience:skillpath-api}") String expectedAudience,
            JsonMapper mapper) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.expectedIssuer = expectedIssuer;
        this.expectedAudience = expectedAudience;
        this.mapper = mapper;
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
        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = hmac(signingInput, "HmacSHA256");
        byte[] providedSig = decodeBase64Url(parts[2]);
        if (!MessageDigest.isEqual(expectedSig, providedSig)) {
            throw new AfApiException(401, "ASSINATURA_INVALIDA", "Assinatura do token inválida");
        }

        Map<?, ?> claims = parseClaims(parts[1]);
        String iss = asString(claims.get("iss"));
        String aud = asString(claims.get("aud"));
        String sub = asString(claims.get("sub"));
        Long exp = asLong(claims.get("exp"));

        if (!expectedIssuer.equals(iss) || !expectedAudience.equals(aud) || sub == null || exp == null) {
            throw new AfApiException(401, "CLAIMS_INVALIDAS", "Claims obrigatórias ausentes ou inválidas");
        }
        if (Instant.now().getEpochSecond() >= exp) {
            throw new AfApiException(401, "TOKEN_EXPIRADO", "Token expirado");
        }

        Long alunoId = asLong(claims.get("alunoId"));
        List<String> scopes = parseScopes(claims.get("scope"));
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
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(secretBytes, algorithm));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<?, ?> parseClaims(String payloadB64) {
        try {
            return mapper.readValue(decodeBase64Url(payloadB64), Map.class);
        } catch (RuntimeException e) {
            throw new AfApiException(401, "TOKEN_INVALIDO", "Payload do token ilegível");
        }
    }

    private byte[] decodeBase64Url(String value) {
        try {
            return Base64.getUrlDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new AfApiException(401, "TOKEN_INVALIDO", "Codificação Base64 do token inválida");
        }
    }

    private static String asString(Object value) {
        return value instanceof String s && !s.isBlank() ? s : null;
    }

    private static Long asLong(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }

    private static List<String> parseScopes(Object value) {
        if (!(value instanceof String s) || s.isBlank()) {
            return List.of();
        }
        return List.of(s.trim().split("\\s+"));
    }
}