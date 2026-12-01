package com.example.devops;

import com.example.devops.af.competencia.adapter.HttpMlClientAdapter;
import com.example.devops.af.competencia.application.ClassificarCompetenciasUseCase;
import com.example.devops.af.competencia.application.MlClientPort;
import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.AfAuthService;
import com.example.devops.domain.Aluno;
import com.example.devops.domain.Plano;
import com.example.devops.repository.AlunoRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AfCompetenciaTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AlunoRepository alunoRepository;
    @Autowired private AfAuthService authService;
    @Autowired private ClassificarCompetenciasUseCase useCase;
    @Autowired private JsonMapper mapper;

    @MockitoBean private MlClientPort mlClientPort;

    private Aluno aluno;

    @BeforeEach
    void setup() {
        alunoRepository.deleteAll();
        aluno = alunoRepository.save(new Aluno("Gabriel Baldi", Plano.BASICO));
    }

    @Test
    void deveClassificarCompetenciasComSucesso() throws Exception {
        String token = authService.emitirToken("usr-1", aluno.getId(), List.of("ml:classify"), 300);
        when(mlClientPort.classificar(any(), eq("req-ok-1"))).thenReturn(
                new MlClientPort.ResultadoMl("competencias-v1", List.of(
                        new MlClientPort.ClassificacaoItem("JAVA", "AVANCADO", 0.93)
                ))
        );

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Request-Id", "req-ok-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alunoId": %d, "competencias": [{"codigo": "JAVA", "pontuacao": 85}]}
                                """.formatted(aluno.getId())))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "req-ok-1"))
                .andExpect(jsonPath("$.alunoId").value(aluno.getId()))
                .andExpect(jsonPath("$.modeloVersao").value("competencias-v1"))
                .andExpect(jsonPath("$.classificacoes[0].nivel").value("AVANCADO"));
    }

    @Test
    void deveValidarAutenticacaoAutorizacaoENotFound() throws Exception {
        mockMvc.perform(post("/api/af/competencias/classificar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alunoId\": 1, \"competencias\": []}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.code").value("NAO_AUTENTICADO"));

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("X-Request-Id", " ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalido"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("JSON_INVALIDO"));

        String tokenOutro = authService.emitirToken("usr-2", 999L, List.of("ml:classify"), 300);
        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + tokenOutro)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alunoId": %d, "competencias": [{"codigo": "JAVA", "pontuacao": 50}]}
                                """.formatted(aluno.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACESSO_NEGADO"));

        String tokenSemAluno = authService.emitirToken("usr-3", null, List.of("ml:train"), 300);
        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + tokenSemAluno)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alunoId": %d, "competencias": [{"codigo": "JAVA", "pontuacao": 50}]}
                                """.formatted(aluno.getId())))
                .andExpect(status().isForbidden());

        String tokenSemEscopo = authService.emitirToken("usr-1", aluno.getId(), List.of("ml:train"), 300);
        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + tokenSemEscopo)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alunoId\":" + aluno.getId() + ",\"competencias\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ESCOPO_INSUFICIENTE"));

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + tokenOutro)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alunoId\": 0, \"competencias\": []}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + tokenOutro)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"competencias\": []}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + tokenOutro)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alunoId": 999, "competencias": [{"codigo": "JAVA", "pontuacao": 50}]}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ALUNO_NAO_ENCONTRADO"));
    }

    @Test
    void deveValidarCompetenciasInvalidas() throws Exception {
        String token = authService.emitirToken("usr-1", aluno.getId(), List.of("ml:classify"), 300);

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alunoId": %d, "competencias": []}
                                """.formatted(aluno.getId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.violations[0].code").value("TAMANHO_INVALIDO"));

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alunoId": %d}
                                """.formatted(aluno.getId())))
                .andExpect(status().isUnprocessableEntity());

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 51; i++) {
            if (i > 0) sb.append(",");
            sb.append("{\"codigo\":\"C_").append(i).append("\",\"pontuacao\":50}");
        }
        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alunoId\": " + aluno.getId() + ", \"competencias\": [" + sb + "]}"))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/af/competencias/classificar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "alunoId": %d,
                                  "competencias": [
                                    null,
                                    {"codigo": null, "pontuacao": null},
                                    {"codigo": "java-minusculo", "pontuacao": -1},
                                    {"codigo": "JAVA", "pontuacao": 101},
                                    {"codigo": "JAVA", "pontuacao": 50}
                                  ]
                                }
                                """.formatted(aluno.getId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPETENCIAS_INVALIDAS"));

        var cmdNaN = new ClassificarCompetenciasUseCase.Comando(
                aluno.getId(), List.of(new MlClientPort.CompetenciaEntrada("JAVA", Double.NaN)));
        var pAluno = new AfAuthService.Principal("u1", aluno.getId(), List.of("ml:classify"));
        assertThrows(AfApiException.class, () -> useCase.executar(cmdNaN, pAluno, "req-nan"));
    }

    @Test
    void deveCobrirTodosOsCaminhosDoAuthService() {
        String valido = authService.emitirToken("u1", 10L, List.of("ml:train"), 300);
        AfAuthService.Principal principal = authService.autenticar("Bearer " + valido);
        assertTrue(principal.hasScope("ml:train"));
        assertFalse(principal.hasScope("outro"));

        assertThrows(AfApiException.class, () -> authService.autenticar("Basic abc"));
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer apenas.duas"));
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer a.b.!!!invalido"));
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + valido.substring(0, valido.length() - 2) + "AA"));

        String expirado = authService.emitirToken("u1", 10L, List.of(), -10);
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + expirado));

        AfAuthService outroEmissor = new AfAuthService("credencial-jwt-exclusiva-aos-testes-do-core", "outro-iss", "skillpath-api", mapper);
        String tokenOutroIss = outroEmissor.emitirToken("u1", 10L, List.of(), 300);
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + tokenOutroIss));

        AfAuthService outraAud = new AfAuthService("credencial-jwt-exclusiva-aos-testes-do-core", "skillpath-af", "outra-aud", mapper);
        String tokenOutraAud = outraAud.emitirToken("u1", 10L, List.of(), 300);
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + tokenOutraAud));

        String tokenSubVazio = authService.emitirToken(" ", 10L, List.of(), 300);
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + tokenSubVazio));

        String hB64 = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8));

        // Payload ilegível assinado
        String badPayload = Base64.getUrlEncoder().withoutPadding().encodeToString("{quebrado".getBytes(StandardCharsets.UTF_8));
        String sigBad = Base64.getUrlEncoder().withoutPadding().encodeToString(authService.hmac(hB64 + "." + badPayload, "HmacSHA256"));
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + hB64 + "." + badPayload + "." + sigBad));

        // Token sem exp e sem sub
        String noExpPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"iss\":\"skillpath-af\",\"aud\":\"skillpath-api\",\"sub\":\"u1\"}".getBytes(StandardCharsets.UTF_8));
        String sigNoExp = Base64.getUrlEncoder().withoutPadding().encodeToString(authService.hmac(hB64 + "." + noExpPayload, "HmacSHA256"));
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + hB64 + "." + noExpPayload + "." + sigNoExp));

        String noSubPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"iss\":\"skillpath-af\",\"aud\":\"skillpath-api\"}".getBytes(StandardCharsets.UTF_8));
        String sigNoSub = Base64.getUrlEncoder().withoutPadding().encodeToString(authService.hmac(hB64 + "." + noSubPayload, "HmacSHA256"));
        assertThrows(AfApiException.class, () -> authService.autenticar("Bearer " + hB64 + "." + noSubPayload + "." + sigNoSub));

        // Token válido sem campo scope
        long expFuturo = Instant.now().getEpochSecond() + 300;
        String noScopePayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("{\"iss\":\"skillpath-af\",\"aud\":\"skillpath-api\",\"sub\":\"u1\",\"exp\":" + expFuturo + "}").getBytes(StandardCharsets.UTF_8));
        String sigNoScope = Base64.getUrlEncoder().withoutPadding().encodeToString(authService.hmac(hB64 + "." + noScopePayload, "HmacSHA256"));
        assertTrue(authService.autenticar("Bearer " + hB64 + "." + noScopePayload + "." + sigNoScope).scopes().isEmpty());

        assertThrows(IllegalStateException.class, () -> authService.hmac("x", "ALGO_INEXISTENTE"));
    }

    @Test
    void deveTestarHttpMlClientAdapterComServidorReal() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        int port = server.getAddress().getPort();
        String baseUrl = "http://127.0.0.1:" + port;

        final int[] statusToReturn = {200};
        final String[] bodyToReturn = {"{\"modeloVersao\":\"competencias-v1\",\"classificacoes\":[{\"codigo\":\"JAVA\",\"nivel\":\"AVANCADO\",\"confianca\":0.91}]}"};
        final long[] delayMs = {0};

        server.createContext("/internal/v1/classificacoes", exchange -> {
            if (delayMs[0] > 0) {
                try { Thread.sleep(delayMs[0]); } catch (InterruptedException ignored) { }
            }
            byte[] bytes = bodyToReturn[0].getBytes(StandardCharsets.UTF_8);
            int status = exchange.getRequestHeaders().containsKey("Upgrade") ? 400 : statusToReturn[0];
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        try {
            HttpMlClientAdapter adapter = new HttpMlClientAdapter(baseUrl, "tok", mapper);
            List<MlClientPort.CompetenciaEntrada> entradas = List.of(new MlClientPort.CompetenciaEntrada("JAVA", 90.0));

            MlClientPort.ResultadoMl ok = adapter.classificar(entradas, "req-1");
            assertEquals("competencias-v1", ok.modeloVersao());

            bodyToReturn[0] = "{\"modeloVersao\":\"\",\"classificacoes\":[]}";
            assertEquals(502, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-2")).getStatus());

            bodyToReturn[0] = "{\"modeloVersao\":\"v1\"}";
            assertEquals(502, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-3")).getStatus());

            bodyToReturn[0] = "{\"classificacoes\":[]}";
            assertEquals(502, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-null")).getStatus());

            bodyToReturn[0] = "{quebrado";
            assertEquals(502, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-4")).getStatus());

            statusToReturn[0] = 422;
            bodyToReturn[0] = "{\"status\":422,\"code\":\"COMPETENCIAS_INVALIDAS\",\"title\":\"Erro\",\"requestId\":\"r\",\"violations\":[{\"field\":\"f\",\"code\":\"c\"}]}";
            assertEquals(422, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-5")).getStatus());

            bodyToReturn[0] = "{\"status\":422,\"code\":\"COMPETENCIAS_INVALIDAS\",\"title\":\"Erro\",\"requestId\":\"r\"}";
            assertEquals(422, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-6")).getStatus());

            statusToReturn[0] = 500;
            bodyToReturn[0] = "{}";
            assertEquals(502, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-7")).getStatus());

            statusToReturn[0] = 200;
            delayMs[0] = 1800;
            assertEquals(504, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-8")).getStatus());

            delayMs[0] = 0;
            Thread.currentThread().interrupt();
            assertEquals(503, assertThrows(AfApiException.class, () -> adapter.classificar(entradas, "req-int")).getStatus());
            Thread.interrupted();
        } finally {
            server.stop(0);
        }

        HttpMlClientAdapter offline = new HttpMlClientAdapter("http://127.0.0.1:1", "tok", mapper);
        assertEquals(503, assertThrows(AfApiException.class,
                () -> offline.classificar(List.of(new MlClientPort.CompetenciaEntrada("JAVA", 80.0)), "req-9")).getStatus());
    }
}
