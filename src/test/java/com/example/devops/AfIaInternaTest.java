package com.example.devops;

import com.example.devops.af.shared.AfAuthService;
import com.example.devops.curso.application.CursoService;
import com.example.devops.domain.Aluno;
import com.example.devops.domain.Plano;
import com.example.devops.dto.ConclusaoCursoDTO;
import com.example.devops.repository.AlunoRepository;
import com.example.devops.service.AlunoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "af.ia.internal-token=credencial-tecnica-apenas-para-testes",
        "af.ia.approval-secret=credencial-aprovacao-apenas-para-testes",
        "af.training.dispatch.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AfIaInternaTest {
    private static final String TOKEN_TECNICO = "credencial-tecnica-apenas-para-testes";
    private static final String CHAVE_APROVACAO = "credencial-aprovacao-apenas-para-testes";
    private static final String TITULAR = "usuário|titular";
    private static final String EFEITOS = "/internal/v1/agente/efeitos";

    @Autowired private MockMvc mvc;
    @Autowired private AfAuthService auth;
    @Autowired private AlunoRepository alunos;
    @Autowired private AlunoService alunoService;
    @Autowired private CursoService cursos;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void rejeitaEfeitosMalformadosEParametrosForaDoContrato() throws Exception {
        long aluno = aluno();
        String acao = "ffffffff-abcd-4abc-8333-ffffffffffff";
        String valido = """
                {"acaoId":"%s","versao":1,"alunoId":%d,"tipo":"REGISTRAR_META_ESTUDO",
                 "parametros":{"cursoId":12},"expiraEm":"2027-01-01T00:00:00Z"}
                """.formatted(acao, aluno);
        mvc.perform(efeitoBruto(aluno, "{", acao)).andExpect(status().isBadRequest());
        for (String corpo : List.of("[]", "{}", valido.replace("REGISTRAR_META_ESTUDO", "OUTRO"),
                valido.replace("{\"cursoId\":12}", "12"), valido.replace("{\"cursoId\":12}", "{}"),
                valido.replace(":12}", ":0}"), valido.replace(":12}", ":12.5}"),
                valido.replace(":12}", ":9007199254740992}"), valido.replace(":12}", ":9223372036854775809}"),
                valido.replace("2027-01-01T00:00:00Z", "amanhã"))) {
            mvc.perform(efeitoBruto(aluno, corpo, acao)).andExpect(status().isUnprocessableContent());
        }
        for (String id : List.of("inválido", acao.toUpperCase(java.util.Locale.ROOT))) {
            mvc.perform(efeitoBruto(aluno, valido.replace(acao, id), id)).andExpect(status().isBadRequest());
        }
        mvc.perform(efeitoBruto(aluno, valido, "diferente")).andExpect(status().isBadRequest());
        mvc.perform(efeitoBruto(aluno, valido, acao)).andExpect(status().isForbidden());
    }

    @Test
    void contextoRejeitaAlunosInvalidosEDelegacaoSemVinculo() throws Exception {
        long aluno = aluno();
        for (String id : List.of("nao-numerico", "0", "9007199254740992")) {
            mvc.perform(get("/internal/v1/alunos/{id}/contexto-ia", id).header("X-AF-Servico", TOKEN_TECNICO)
                            .header("X-AF-Finalidade", "agente:plan")
                            .header("Authorization", bearer(TITULAR, aluno, "agente:plan")))
                    .andExpect(status().isBadRequest());
        }
        String semAluno = "Bearer " + auth.emitirToken(TITULAR, null, List.of("agente:plan"), 300);
        mvc.perform(contexto(aluno).header("Authorization", semAluno).header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/internal/v1/alunos/{id}/contexto-ia", aluno).header("X-AF-Servico", "incorreto")
                        .header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder efeitoBruto(long aluno, String corpo, String chave) {
        return post(EFEITOS).header("Authorization", bearer(TITULAR, aluno, "agente:authorize"))
                .header("X-AF-Servico", TOKEN_TECNICO).header("Idempotency-Key", chave)
                .contentType("application/json").content(corpo);
    }

    @Test
    void contextoIncluiConclusaoComIdEInfereApenasLegadosDeNomeUnico() throws Exception {
        long aluno = aluno();
        var homonimo = cursos.criar("Homônimo AF");
        var outroHomonimo = cursos.criar("Homônimo AF");
        var legadoUnico = cursos.criar("Legado AF único");
        cursos.criar("Legado AF ambíguo");
        cursos.criar("Legado AF ambíguo");
        for (String nome : List.of(legadoUnico.getNome(), "Legado AF ambíguo", "Legado AF removido")) {
            jdbc.update("insert into historico_notas (aluno_id, curso_nome, nota) values (?, ?, 8)", aluno, nome);
        }
        ConclusaoCursoDTO conclusao = new ConclusaoCursoDTO();
        conclusao.setCursoId(homonimo.getId());
        conclusao.setNota(9.0);
        alunoService.processarConclusao(aluno, conclusao);

        mvc.perform(get("/internal/v1/alunos/{id}/contexto-ia", aluno)
                        .header("Authorization", bearer(TITULAR, aluno, "recomendacoes:read"))
                        .header("X-AF-Servico", TOKEN_TECNICO)
                        .header("X-AF-Finalidade", "recomendacoes:read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alunoId").value(aluno))
                .andExpect(jsonPath("$.cursosConcluidosIds.length()").value(2))
                .andExpect(jsonPath("$.cursosConcluidosIds[0]").value(homonimo.getId()))
                .andExpect(jsonPath("$.cursosConcluidosIds[1]").value(legadoUnico.getId()))
                .andExpect(jsonPath("$.cursos[*].cursoId").value(hasItem(outroHomonimo.getId().intValue())))
                .andExpect(jsonPath("$.nome").doesNotExist())
                .andExpect(jsonPath("$.historico").doesNotExist());
        assertEquals(9.0, alunoService.buscarPorId(aluno).getHistorico().get(homonimo.getNome()));
    }

    @Test
    void contextoValidaCredencialDelegacaoFinalidadeEscopoETitular() throws Exception {
        long aluno = aluno();
        String recomendacoes = bearer(TITULAR, aluno, "recomendacoes:read");
        String planejar = bearer(TITULAR, aluno, "agente:plan");
        mvc.perform(contexto(aluno).header("Authorization", planejar)
                        .header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isOk());
        mvc.perform(contexto(aluno).header("Authorization", recomendacoes)
                        .header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isForbidden());
        mvc.perform(contexto(aluno).header("Authorization", recomendacoes)
                        .header("X-AF-Finalidade", "ml:train"))
                .andExpect(status().isForbidden());
        mvc.perform(contexto(aluno).header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/v1/alunos/{id}/contexto-ia", aluno)
                        .header("Authorization", planejar)
                        .header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isUnauthorized());
        mvc.perform(contexto(aluno + 1).header("Authorization", planejar)
                        .header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isForbidden());
        mvc.perform(contexto(aluno + 1000).header("Authorization", bearer(TITULAR, aluno + 1000, "agente:plan"))
                        .header("X-AF-Finalidade", "agente:plan"))
                .andExpect(status().isNotFound());
    }

    @Test
    void gravaMetaUmaVezERevalidaTitularParametrosEValidade() throws Exception {
        long aluno = aluno();
        long curso = cursos.criar("Meta AF").getId();
        UUID acao = UUID.randomUUID();
        Instant expira = Instant.now().plusSeconds(40);
        String assinatura = assinatura(TITULAR, acao, 1, aluno, curso, expira);
        MvcResult original = mvc.perform(efeito(aluno, acao, 1, curso, expira, assinatura, TITULAR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metaId").isString())
                .andReturn();
        MvcResult repetido = mvc.perform(efeito(aluno, acao, 1, curso, expira, assinatura, TITULAR))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(original.getResponse().getContentAsString(), repetido.getResponse().getContentAsString());

        mvc.perform(efeito(aluno, acao, 1, curso + 1, expira, assinatura, TITULAR))
                .andExpect(status().isForbidden());
        mvc.perform(efeito(aluno, acao, 2, curso, expira, assinatura(TITULAR, acao, 2, aluno, curso, expira), TITULAR))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCIA_CONFLITANTE"));
        mvc.perform(efeito(aluno, acao, 1, curso, expira, assinatura("outro", acao, 1, aluno, curso, expira), "outro"))
                .andExpect(status().isForbidden());
        UUID vencida = UUID.randomUUID();
        Instant expirou = Instant.now().minusSeconds(1);
        mvc.perform(efeito(aluno, vencida, 1, curso, expirou, assinatura(TITULAR, vencida, 1, aluno, curso, expirou), TITULAR))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACAO_EXPIRADA"));

        long inexistente = 9_007_199_254_740_991L;
        UUID outra = UUID.randomUUID();
        mvc.perform(efeito(aluno, outra, 1, inexistente, expira, assinatura(TITULAR, outra, 1, aluno, inexistente, expira), TITULAR))
                .andExpect(status().isNotFound());
        MvcResult segunda = mvc.perform(efeito(aluno, outra, 1, curso, expira,
                        assinatura(TITULAR, outra, 1, aluno, curso, expira), TITULAR))
                .andExpect(status().isOk())
                .andReturn();
        assertNotEquals(original.getResponse().getContentAsString(), segunda.getResponse().getContentAsString());
    }

    @Test
    void requisicoesConcorrentesRetornamAMesmaMeta() throws Exception {
        long aluno = aluno();
        long curso = cursos.criar("Meta AF concorrente").getId();
        UUID acao = UUID.randomUUID();
        Instant expira = Instant.now().plusSeconds(40);
        String assinatura = assinatura(TITULAR, acao, 1, aluno, curso, expira);
        CountDownLatch iniciar = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var primeira = executor.submit(() -> executarQuandoLiberado(iniciar, aluno, acao, curso, expira, assinatura));
            var segunda = executor.submit(() -> executarQuandoLiberado(iniciar, aluno, acao, curso, expira, assinatura));
            iniciar.countDown();
            assertEquals(primeira.get(10, TimeUnit.SECONDS), segunda.get(10, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private String executarQuandoLiberado(CountDownLatch iniciar, long aluno, UUID acao, long curso,
                                          Instant expira, String assinatura) throws Exception {
        iniciar.await();
        return mvc.perform(efeito(aluno, acao, 1, curso, expira, assinatura, TITULAR))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private long aluno() {
        return alunos.save(new Aluno("Aluno interno AF", Plano.BASICO)).getId();
    }

    private String bearer(String titular, long aluno, String escopo) {
        return "Bearer " + auth.emitirToken(titular, aluno, List.of(escopo), 300);
    }

    private MockHttpServletRequestBuilder contexto(long aluno) {
        return get("/internal/v1/alunos/{id}/contexto-ia", aluno).header("X-AF-Servico", TOKEN_TECNICO);
    }

    private MockHttpServletRequestBuilder efeito(long aluno, UUID acao, long versao, long curso, Instant expira,
                                                  String assinatura, String titular) {
        return post(EFEITOS)
                .header("Authorization", bearer(titular, aluno, "agente:authorize"))
                .header("X-AF-Servico", TOKEN_TECNICO)
                .header("X-AF-Autorizacao", assinatura)
                .header("Idempotency-Key", acao.toString())
                .contentType("application/json")
                .content("""
                        {"acaoId":"%s","versao":%d,"alunoId":%d,"tipo":"REGISTRAR_META_ESTUDO",
                         "parametros":{"cursoId":%d}, "expiraEm":"%s"}
                        """.formatted(acao, versao, aluno, curso, expira));
    }

    private static String assinatura(String titular, UUID acao, long versao, long aluno, long curso, Instant expira)
            throws Exception {
        var codificador = Base64.getUrlEncoder().withoutPadding();
        byte[] parametros = ("{\"cursoId\":" + curso + "}").getBytes(StandardCharsets.UTF_8);
        String digest = codificador.encodeToString(MessageDigest.getInstance("SHA-256").digest(parametros));
        String autorizacao = String.join("\n", "skillpath-af:registrar-meta:v1",
                codificador.encodeToString(titular.getBytes(StandardCharsets.UTF_8)), acao.toString(),
                Long.toString(versao), Long.toString(aluno), "REGISTRAR_META_ESTUDO", digest, expira.toString());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(CHAVE_APROVACAO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return codificador.encodeToString(mac.doFinal(autorizacao.getBytes(StandardCharsets.UTF_8)));
    }
}
