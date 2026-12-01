package com.example.devops.af.shared;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "af.lab.enabled=true",
        "af.lab.ana-password=teste-ana-usado-apenas-em-memoria",
        "af.lab.bia-password=teste-bia-usado-apenas-em-memoria",
        "af.auth.jwt-secret=teste-jwt-usado-apenas-em-memoria-para-assinatura",
        "spring.datasource.url=jdbc:h2:mem:af-lab-session;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        "af.training.dispatch.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AfLabSessionTest {
    @Autowired MockMvc mvc;
    @Autowired AfAuthService auth;
    @Autowired AfLabSessionController lab;
    @Autowired com.example.devops.service.AlunoService alunos;
    @Autowired com.example.devops.curso.application.CursoService cursos;

    @Test
    void autenticaSomenteIdentidadesSinteticasEVinculaAlunoNoServidor() throws Exception {
        login("{\"usuario\":\"ana\",\"senha\":\"errada\"}").andExpect(status().isUnauthorized());
        login("{\"usuario\":\"desconhecido\",\"senha\":\"teste-ana-usado-apenas-em-memoria\"}")
                .andExpect(status().isUnauthorized());
        login("{}").andExpect(status().isUnauthorized());

        String ana = login("{\"usuario\":\"ana\",\"senha\":\"teste-ana-usado-apenas-em-memoria\",\"alunoId\":999}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Ana (Laboratório AF)"))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
                .andExpect(header().string("Set-Cookie", containsString("SameSite=Strict")))
                .andReturn().getResponse().getHeader("Set-Cookie").split(";")[0].split("=", 2)[1];
        String bia = login("{\"usuario\":\"bia\",\"senha\":\"teste-bia-usado-apenas-em-memoria\"}")
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("Set-Cookie").split(";")[0].split("=", 2)[1];

        var titular = auth.autenticar("Bearer " + ana);
        assertThat(titular.alunoId()).isPositive().isNotEqualTo(999L)
                .isNotEqualTo(auth.autenticar("Bearer " + bia).alunoId());
        assertThat(titular.sub()).isEqualTo("laboratorio:ana");
        mvc.perform(get("/api/af/sessao/gestao").header("Authorization", "Bearer " + ana))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/af/sessao/gestao").header("Authorization", "Bearer " + bia))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/af/sessao/gestao")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/af/sessao").cookie(new Cookie("skillpath_af", ana)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.alunoId").value(titular.alunoId()));
        mvc.perform(get("/api/af/sessao")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/af/sessao").cookie(new Cookie("skillpath_af", "invalido")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/af/sessao").cookie(new Cookie("skillpath_af",
                        auth.emitirToken("terceiro", titular.alunoId(), java.util.List.of(), 60))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/af/sessao").cookie(new Cookie("skillpath_af",
                        auth.emitirToken(titular.sub(), 999L, java.util.List.of(), 60))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/af/sessao").cookie(new Cookie("skillpath_af",
                        auth.emitirToken("laboratorio:terceiro", titular.alunoId(), java.util.List.of(), 60))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/af/sessao/sair").contentType("application/json"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
    }

    @Test
    void reaproveitaAlunosECursosDoLaboratorio() {
        alunos.criar("Ana (Laboratório AF)", com.example.devops.domain.Plano.PREMIUM);
        long totalAlunos = alunos.listar().size();
        long totalCursos = cursos.listar().size();
        lab.provisionar();
        assertThat(alunos.listar()).hasSize((int) totalAlunos);
        assertThat(cursos.listar()).hasSize((int) totalCursos);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> new AfLabSessionController(auth, alunos, cursos, "curta", "tambem-curta"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private org.springframework.test.web.servlet.ResultActions login(String payload) throws Exception {
        return mvc.perform(post("/api/af/sessao").contentType("application/json").content(payload));
    }
}
