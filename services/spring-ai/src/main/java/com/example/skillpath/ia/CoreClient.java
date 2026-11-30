package com.example.skillpath.ia;

import com.example.skillpath.ia.AfIdentity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.function.Supplier;

import static com.example.skillpath.ia.Contrato.*;

@Component
final class CoreClient implements CorePort {
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
    private final RestClient core;
    private final String token;
    private final byte[] approval;
    private final ObjectMapper json;

    CoreClient(@Value("${af.ia.core-url}") String url,
               @Value("${af.ia.internal-token}") String token,
               @Value("${af.ia.approval-secret}") String approval,
               RestClient.Builder builder, ObjectMapper json) {
        var transport = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(4));
        this.core = builder.requestFactory(factory).baseUrl(url).build();
        this.token = token;
        this.approval = approval.getBytes(StandardCharsets.UTF_8);
        this.json = json;
    }

    @Override
    public Contexto context(User user, String purpose, String requestId) {
        checkConfiguration();
        var context = request(() -> core.get()
                .uri("/internal/v1/alunos/{id}/contexto-ia", user.alunoId())
                .headers(headers -> authorize(headers, user, requestId))
                .header("X-AF-Finalidade", purpose)
                .retrieve().onStatus(HttpStatusCode::isError, (req, response) -> error(response.getStatusCode()))
                .body(Contexto.class));
        if (context == null || !user.alunoId().equals(context.alunoId()) || context.cursos() == null
                || context.cursosConcluidosIds() == null) {
            throw invalidResponse();
        }
        var ids = new HashSet<Long>();
        for (Curso curso : context.cursos()) {
            if (curso == null || !AfIdentity.validId(curso.cursoId()) || curso.nome() == null
                    || curso.nome().isBlank() || !ids.add(curso.cursoId())) {
                throw invalidResponse();
            }
        }
        if (!context.cursosConcluidosIds().stream().allMatch(AfIdentity::validId)) {
            throw invalidResponse();
        }
        return context;
    }

    @Override
    public Resultado execute(User user, Efeito effect, String requestId) {
        checkConfiguration();
        if (approval.length < 32 || MessageDigest.isEqual(approval, token.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(503, "CORE_INDISPONIVEL", "Autorização da integração ainda não configurada");
        }
        var result = request(() -> core.post().uri("/internal/v1/agente/efeitos")
                .headers(headers -> authorize(headers, user, requestId))
                .header("Idempotency-Key", effect.acaoId().toString())
                .header("X-AF-Autorizacao", signedApproval(user, effect))
                .contentType(MediaType.APPLICATION_JSON)
                .body(effect)
                .retrieve().onStatus(HttpStatusCode::isError, (req, response) -> error(response.getStatusCode()))
                .body(Resultado.class));
        if (result == null || result.metaId() == null) {
            throw invalidResponse();
        }
        return result;
    }

    private void checkConfiguration() {
        if (token.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new ApiException(503, "CORE_INDISPONIVEL", "Credencial técnica ainda não configurada");
        }
    }

    private void authorize(HttpHeaders headers, User user, String requestId) {
        headers.set(HttpHeaders.AUTHORIZATION, user.bearer());
        headers.set("X-AF-Servico", token);
        headers.set("X-Request-Id", requestId);
    }

    private String signedApproval(User user, Efeito effect) {
        try {
            String hash = BASE64.encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsBytes(effect.parametros())));
            String body = String.join("\n", "skillpath-af:registrar-meta:v1",
                    BASE64.encodeToString(user.subject().getBytes(StandardCharsets.UTF_8)),
                    effect.acaoId().toString(), Integer.toString(effect.versao()), effect.alunoId().toString(),
                    effect.tipo(), hash, effect.expiraEm().toString());
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(approval, "HmacSHA256"));
            return BASE64.encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException | JsonProcessingException exception) {
            throw new IllegalStateException("Não foi possível assinar a autorização", exception);
        }
    }

    private static <T> T request(Supplier<T> call) {
        try {
            return call.get();
        } catch (ResourceAccessException exception) {
            if (exception.getCause() instanceof HttpTimeoutException) {
                throw new ApiException(504, "CORE_TIMEOUT", "O Core excedeu o prazo de resposta");
            }
            throw new ApiException(503, "CORE_INDISPONIVEL", "O Core está indisponível");
        } catch (RestClientException exception) {
            throw invalidResponse();
        }
    }

    private static void error(HttpStatusCode status) {
        throw switch (status.value()) {
            case 401 -> new ApiException(401, "TOKEN_INVALIDO", "Credencial rejeitada pelo Core");
            case 403 -> new ApiException(403, "ACESSO_NEGADO", "Acesso rejeitado pelo Core");
            case 404 -> new ApiException(404, "RECURSO_NAO_ENCONTRADO", "Aluno ou curso não encontrado");
            case 409 -> new ApiException(409, "ACAO_EXPIRADA", "A autorização expirou ou o efeito está em conflito");
            case 429 -> new ApiException(429, "CORE_OCUPADO", "O Core atingiu o limite de solicitações");
            case 503 -> new ApiException(503, "CORE_INDISPONIVEL", "O Core está indisponível");
            case 504 -> new ApiException(504, "CORE_TIMEOUT", "O Core excedeu o prazo de resposta");
            default -> invalidResponse();
        };
    }

    private static ApiException invalidResponse() {
        return new ApiException(502, "CORE_FORA_DO_CONTRATO", "Resposta fora do contrato do Core");
    }
}
