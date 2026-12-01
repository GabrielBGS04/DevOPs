package com.example.devops.af.competencia.adapter;

import com.example.devops.af.competencia.application.MlClientPort;
import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.ProblemResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class HttpMlClientAdapter implements MlClientPort {

    private final String mlUrl;
    private final String internalToken;
    private final JsonMapper mapper;
    private final HttpClient httpClient;

    public HttpMlClientAdapter(
            @Value("${af.ml.url:http://localhost:8000}") String mlUrl,
            @Value("${af.ml.internal-token:skillpath-internal-dev-token}") String internalToken,
            JsonMapper mapper) {
        this.mlUrl = mlUrl;
        this.internalToken = internalToken;
        this.mapper = mapper;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(300))
                .build();
    }

    @Override
    public ResultadoMl classificar(List<CompetenciaEntrada> competencias, String requestId) {
        try {
            String body = mapper.writeValueAsString(Map.of("competencias", competencias));
            HttpRequest request = HttpRequest.newBuilder(URI.create(mlUrl + "/internal/v1/classificacoes"))
                    .timeout(Duration.ofMillis(1500))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + internalToken)
                    .header("X-Request-Id", requestId)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return parseSucesso(response.body());
            }
            if (response.statusCode() == 422) {
                ProblemResponse problem = mapper.readValue(response.body(), ProblemResponse.class);
                List<ProblemResponse.Violation> violations = problem.violations() == null ? List.of() : problem.violations();
                throw new AfApiException(422, problem.code(), problem.title(), violations);
            }
            throw new AfApiException(502, "ML_RESPOSTA_INVALIDA", "Serviço de ML retornou status inesperado: " + response.statusCode());
        } catch (AfApiException e) {
            throw e;
        } catch (HttpTimeoutException e) {
            throw new AfApiException(504, "ML_TIMEOUT", "Tempo limite excedido ao consultar o serviço de ML");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AfApiException(503, "ML_INDISPONIVEL", "Consulta ao serviço de ML interrompida");
        } catch (IOException | RuntimeException e) {
            throw new AfApiException(503, "ML_INDISPONIVEL", "Serviço de ML temporariamente indisponível");
        }
    }

    private ResultadoMl parseSucesso(String json) {
        try {
            ResultadoMl resultado = mapper.readValue(json, ResultadoMl.class);
            if (resultado.modeloVersao() == null || resultado.modeloVersao().isBlank() || resultado.classificacoes() == null) {
                throw new AfApiException(502, "ML_CONTRATO_INVALIDO", "Resposta do serviço de ML fora do contrato");
            }
            return resultado;
        } catch (AfApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new AfApiException(502, "ML_CONTRATO_INVALIDO", "Resposta JSON inválida do serviço de ML");
        }
    }
}
