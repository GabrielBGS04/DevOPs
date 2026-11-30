package com.example.skillpath.ia;

import com.example.skillpath.ia.model.ModelService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;

import static com.example.skillpath.ia.Contrato.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "af.auth.jwt-secret=" + AfHttpContractTest.KEY,
        "spring.datasource.url=jdbc:h2:mem:ia-http;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AfHttpContractTest {
    static final String KEY = "fixture-http-signing-key-only-for-tests";
    private static final String URL = "/api/af/recomendacoes";
    private static final String OBJ = "{\"alunoId\":7,\"objetivo\":\" RAG \"}";
    private static final Contexto CONTEXT = new Contexto(7L, List.of(), List.of(new Curso(12L, "Testes")));

    @Autowired private MockMvc mvc;
    @MockitoBean private CorePort core;
    @MockitoBean private ModelService model;

    @Test
    void permiteVerificarTrechoSinteticoSemConsultarModelo() throws Exception {
        mvc.perform(get("/api/af/fontes/guia-qa/1/guia-qa-1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fonte.trechoId").value("guia-qa-1"))
                .andExpect(jsonPath("$.curso").value("Testes Automatizados"));
        mvc.perform(get("/api/af/fontes/guia-qa/2/guia-qa-1"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("FONTE_NAO_ENCONTRADA"));
        verifyNoInteractions(core, model);
    }

    @Test
    void recomendacaoTemFormatoEPropagaIdDeRequisicao() throws Exception {
        when(core.context(any(), eq("recomendacoes:read"), eq("gateway-1"))).thenReturn(CONTEXT);
        when(model.recomendar(CONTEXT, "RAG", 3)).thenReturn(List.of(
                new Recomendacao(12L, "Cobertura de regressão", List.of(new Fonte("qa", "1", "t1", null)))));
        mvc.perform(post(URL).header("Authorization", token("recomendacoes:read"))
                        .header("X-Request-Id", "gateway-1").contentType("application/json").content(OBJ))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "gateway-1"))
                .andExpect(jsonPath("$.status").value("FUNDAMENTADO"))
                .andExpect(jsonPath("$.recomendacoes[0].cursoId").value(12))
                .andExpect(jsonPath("$.recomendacoes[0].fontes[0].trechoId").value("t1"))
                .andExpect(jsonPath("$.recomendacoes[0].fontes[0].pagina").doesNotExist());
    }

    @Test
    void validaCredencialEscopoTitularEFormatoAntesDeConsultarCore() throws Exception {
        mvc.perform(post(URL).contentType("application/json").content(OBJ))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(post(URL).header("Authorization", token("ml:classify"))
                        .contentType("application/json").content(OBJ))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", token("recomendacoes:read"))
                        .contentType("application/json").content(OBJ.replace(":7", ":8")))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", token("recomendacoes:read"))
                        .contentType("application/json").content(OBJ.replace(":7", ":7.5")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(core, model);
    }

    @Test
    void semEvidenciaEIndisponibilidadeSaoResultadosDistintos() throws Exception {
        when(core.context(any(), any(), any())).thenReturn(CONTEXT);
        when(model.recomendar(CONTEXT, "RAG", 3)).thenReturn(List.of())
                .thenThrow(new ApiException(503, "MODELO_INDISPONIVEL", "Modelo indisponível"));
        var request = post(URL).header("Authorization", token("recomendacoes:read"))
                .contentType("application/json").content(OBJ);
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SEM_EVIDENCIA"))
                .andExpect(jsonPath("$.recomendacoes").isEmpty());
        mvc.perform(request).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MODELO_INDISPONIVEL"));
    }

    @Test
    void recusaExigeChaveEDevolveResultadoContratual() throws Exception {
        when(core.context(any(), eq("agente:plan"), any())).thenReturn(CONTEXT);
        when(model.planejar(CONTEXT, "RAG")).thenReturn(java.util.Optional.of(12L));
        String auth = token("agente:plan agente:authorize");
        var response = mvc.perform(post("/api/af/agente/planejar").header("Authorization", auth)
                        .contentType("application/json").content(OBJ))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.acoes[0].status").value("PENDENTE_AUTORIZACAO"))
                .andExpect(jsonPath("$.acoes[0].tipo").value("REGISTRAR_META_ESTUDO"))
                .andReturn().getResponse().getContentAsString();
        String id = com.jayway.jsonpath.JsonPath.read(response, "$.acoes[0].acaoId");
        String decisionPath = "/api/af/agente/acoes/" + id + "/autorizar";
        String decision = "{\"decisao\":\"RECUSAR\",\"versao\":1}";
        mvc.perform(post(decisionPath).header("Authorization", auth).contentType("application/json").content(decision))
                .andExpect(status().isBadRequest());
        mvc.perform(post(decisionPath).header("Authorization", auth).header("Idempotency-Key", "request")
                        .contentType("application/json").content(decision))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECUSADA"))
                .andExpect(jsonPath("$.resultado").doesNotExist());
        verify(core, never()).execute(any(), any(), any());
    }

    private static String token(String scope) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer("skillpath-af").audience("skillpath-api").subject("aluno-7")
                .expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("alunoId", 7).claim("scope", scope)
                .build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        token.sign(new MACSigner(KEY));
        return "Bearer " + token.serialize();
    }
}
