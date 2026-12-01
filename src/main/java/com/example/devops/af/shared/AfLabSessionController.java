package com.example.devops.af.shared;

import com.example.devops.af.competencia.application.ClassificarCompetenciasUseCase;
import com.example.devops.af.treinamento.application.TreinamentoService;
import com.example.devops.curso.application.CursoService;
import com.example.devops.curso.domain.Curso;
import com.example.devops.domain.Aluno;
import com.example.devops.domain.Plano;
import com.example.devops.service.AlunoService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/af/sessao")
@ConditionalOnProperty(name = "af.lab.enabled", havingValue = "true")
class AfLabSessionController {
    private static final String COOKIE = "skillpath_af";
    private static final String PREFIXO = "laboratorio:";
    private static final String GESTAO = "cadastros:manage";
    private static final int DURACAO_SEGUNDOS = 3600;
    private static final List<String> ESCOPOS = List.of(ClassificarCompetenciasUseCase.SCOPE_CLASSIFY,
            TreinamentoService.SCOPE_TRAIN, "recomendacoes:read", "agente:plan", "agente:authorize");
    private static final Map<String, String> NOMES = Map.of(
            "ana", "Ana (Laboratório AF)", "bia", "Bia (Laboratório AF)");
    private static final List<String> CURSOS = List.of(
            "Testes Automatizados", "Fundamentos de Java", "DevOps e Integração Contínua");
    private static final List<String> ESCOPOS_GESTAO = java.util.stream.Stream.concat(
            ESCOPOS.stream(), java.util.stream.Stream.of(GESTAO)).toList();

    record Login(String usuario, String senha) { }
    record Sessao(String usuario, String nome, Long alunoId, boolean gestao) { }

    private final AfAuthService auth;
    private final AlunoService alunos;
    private final CursoService cursos;
    private final Map<String, String> senhas;
    private volatile Map<String, Sessao> sessoes = Map.of();

    AfLabSessionController(AfAuthService auth, AlunoService alunos, CursoService cursos,
                           @Value("${af.lab.ana-password}") String ana,
                           @Value("${af.lab.bia-password}") String bia) {
        this.auth = auth;
        this.alunos = alunos;
        this.cursos = cursos;
        this.senhas = Map.of("ana", ana, "bia", bia);
        if (senhas.values().stream().anyMatch(senha -> senha.length() < 24)) {
            throw new IllegalArgumentException("Senhas individuais do laboratório devem ter ao menos 24 caracteres");
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void provisionar() {
        List<Aluno> cadastrados = alunos.listar();
        sessoes = NOMES.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, item -> {
            String nome = item.getValue();
            Aluno aluno = cadastrados.stream().filter(a -> a.getNome().equals(nome))
                    .min(Comparator.comparing(Aluno::getId)).orElseGet(() -> alunos.criar(nome, Plano.BASICO));
            return new Sessao(item.getKey(), nome, aluno.getId(), "ana".equals(item.getKey()));
        }));
        Set<String> existentes = cursos.listar().stream().map(Curso::getNome).collect(Collectors.toSet());
        CURSOS.stream().filter(nome -> !existentes.contains(nome)).forEach(cursos::criar);
    }

    @PostMapping(consumes = "application/json")
    ResponseEntity<Sessao> entrar(@RequestBody Login login) {
        String usuario = Objects.toString(login.usuario(), "");
        String senha = Objects.toString(login.senha(), "");
        String esperada = senhas.getOrDefault(usuario, "");
        Sessao sessao = sessoes.get(usuario);
        if (sessao == null || !MessageDigest.isEqual(
                esperada.getBytes(StandardCharsets.UTF_8), senha.getBytes(StandardCharsets.UTF_8))) {
            throw new AfApiException(401, "CREDENCIAIS_INVALIDAS", "Usuário ou senha inválidos");
        }
        List<String> escopos = sessao.gestao() ? ESCOPOS_GESTAO : ESCOPOS;
        String jwt = auth.emitirToken(PREFIXO + usuario, sessao.alunoId(), escopos, DURACAO_SEGUNDOS);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Set-Cookie", cookie(jwt, DURACAO_SEGUNDOS)).body(sessao);
    }

    @GetMapping("/gestao")
    ResponseEntity<Void> verificarGestao(@RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!auth.autenticar(authorization).hasScope(GESTAO)) {
            throw new AfApiException(403, "ESCOPO_INSUFICIENTE", "A operação exige acesso à gestão do laboratório");
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    ResponseEntity<Sessao> consultar(@CookieValue(name = COOKIE, defaultValue = "") String jwt) {
        var titular = auth.autenticar("Bearer " + jwt);
        if (!titular.sub().startsWith(PREFIXO)) {
            throw sessaoInvalida();
        }
        Sessao sessao = sessoes.get(titular.sub().substring(PREFIXO.length()));
        if (sessao == null || !sessao.alunoId().equals(titular.alunoId())) {
            throw sessaoInvalida();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(sessao);
    }

    @PostMapping(value = "/sair", consumes = "application/json")
    ResponseEntity<Void> sair() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header("Set-Cookie", cookie("", 0)).build();
    }

    private static AfApiException sessaoInvalida() {
        return new AfApiException(401, "SESSAO_INVALIDA", "Sessão demonstrativa inválida");
    }

    private static String cookie(String jwt, int idade) {
        return ResponseCookie.from(COOKIE, jwt).httpOnly(true).sameSite("Strict")
                .path("/api").maxAge(idade).build().toString();
    }
}
