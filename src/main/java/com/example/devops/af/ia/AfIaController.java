package com.example.devops.af.ia;

import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.AfAuthService;
import com.example.devops.af.shared.AfExceptionHandler;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@Hidden
@RestController
@RequestMapping("/internal/v1")
public class AfIaController {
    private final AfIaService servico;
    private final AfIaCredenciais credenciais;
    private final ObjectReader json;

    public AfIaController(AfIaService servico, AfIaCredenciais credenciais, JsonMapper mapper) {
        this.servico = servico;
        this.credenciais = credenciais;
        this.json = mapper.reader().with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    @GetMapping("/alunos/{alunoId}/contexto-ia")
    public ResponseEntity<AfIaService.Contexto> contexto(
            @PathVariable String alunoId,
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @RequestHeader(value = "X-AF-Servico", required = false) String tokenTecnico,
            @RequestHeader(value = "X-AF-Finalidade", required = false) String finalidade,
            HttpServletRequest request) {
        if (!"recomendacoes:read".equals(finalidade) && !"agente:plan".equals(finalidade)) {
            throw new AfApiException(403, "FINALIDADE_INVALIDA", "Finalidade da consulta inválida");
        }
        var titular = credenciais.autenticar(bearer, tokenTecnico, finalidade);
        long id = alunoId(alunoId);
        credenciais.validarVinculo(titular, id);
        return ResponseEntity.ok().header("X-Request-Id", AfExceptionHandler.resolveRequestId(request))
                .body(servico.consultarContexto(id));
    }

    @PostMapping(value = "/agente/efeitos", consumes = "application/json")
    public ResponseEntity<AfIaService.Resultado> registrarMeta(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @RequestHeader(value = "X-AF-Servico", required = false) String tokenTecnico,
            @RequestHeader(value = "X-AF-Autorizacao", required = false) String autorizacao,
            @RequestHeader(value = "Idempotency-Key", required = false) String chaveIdempotencia,
            @RequestBody byte[] corpo,
            HttpServletRequest request) {
        var titular = credenciais.autenticar(bearer, tokenTecnico, "agente:authorize");
        var comando = lerComando(corpo);
        if (!comando.acaoId().toString().equals(chaveIdempotencia)) {
            throw new AfApiException(400, "CHAVE_IDEMPOTENCIA_INVALIDA", "A chave de execução deve ser o acaoId");
        }
        credenciais.validarVinculo(titular, comando.alunoId());
        String fingerprint = credenciais.validarAutorizacao(titular.sub(), comando, autorizacao);
        return ResponseEntity.ok().header("X-Request-Id", AfExceptionHandler.resolveRequestId(request))
                .body(servico.registrarMeta(titular.sub(), comando, fingerprint));
    }

    private AfIaService.Comando lerComando(byte[] corpo) {
        JsonNode entrada;
        try {
            entrada = json.readTree(corpo);
        } catch (JacksonException e) {
            throw new AfApiException(400, "JSON_INVALIDO", "Corpo JSON inválido");
        }
        if (!entrada.isObject() || entrada.size() != 6) {
            throw comandoInvalido();
        }
        String tipo = entrada.path("tipo").stringValue("");
        JsonNode parametros = entrada.path("parametros");
        if (!AfIaService.TIPO.equals(tipo) || !parametros.isObject() || parametros.size() != 1) {
            throw comandoInvalido();
        }
        UUID acaoId = acaoId(entrada.path("acaoId").stringValue(""));
        long versao = inteiroPositivo(entrada.path("versao"));
        long alunoId = inteiroPositivo(entrada.path("alunoId"));
        long cursoId = inteiroPositivo(parametros.path("cursoId"));
        Instant expiraEm;
        try {
            expiraEm = Instant.parse(entrada.path("expiraEm").stringValue(""));
        } catch (DateTimeParseException e) {
            throw comandoInvalido();
        }
        return new AfIaService.Comando(acaoId, versao, alunoId, cursoId, expiraEm);
    }

    private static long inteiroPositivo(JsonNode valor) {
        if (!valor.isIntegralNumber() || !valor.canConvertToLong()
                || valor.longValue() <= 0 || valor.longValue() > AfAuthService.MAX_SAFE_INTEGER) {
            throw comandoInvalido();
        }
        return valor.longValue();
    }

    private static long alunoId(String valor) {
        try {
            long id = Long.parseLong(valor);
            if (id > 0 && id <= AfAuthService.MAX_SAFE_INTEGER) {
                return id;
            }
        } catch (NumberFormatException e) {
            throw alunoInvalido();
        }
        throw alunoInvalido();
    }

    private static UUID acaoId(String valor) {
        try {
            UUID id = UUID.fromString(valor);
            if (id.toString().equals(valor)) {
                return id;
            }
        } catch (IllegalArgumentException e) {
            throw acaoInvalida();
        }
        throw acaoInvalida();
    }

    private static AfApiException alunoInvalido() {
        return new AfApiException(400, "ALUNO_ID_INVALIDO", "alunoId deve ser um inteiro positivo");
    }

    private static AfApiException acaoInvalida() {
        return new AfApiException(400, "ACAO_ID_INVALIDO", "acaoId deve ser um UUID canônico");
    }

    private static AfApiException comandoInvalido() {
        return new AfApiException(422, "EFEITO_INVALIDO", "Comando para registrar meta inválido");
    }
}
