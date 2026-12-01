package com.example.devops.af.competencia.application;

import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.AfAuthService;
import com.example.devops.af.shared.ProblemResponse;
import com.example.devops.repository.AlunoRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class ClassificarCompetenciasUseCase {
    public static final String SCOPE_CLASSIFY = "ml:classify";

    private static final Pattern CODIGO_PATTERN = Pattern.compile("^[A-Z0-9_]{1,64}$");

    public record Comando(Long alunoId, List<MlClientPort.CompetenciaEntrada> competencias) { }
    public record Resposta(Long alunoId, String modeloVersao, List<MlClientPort.ClassificacaoItem> classificacoes) { }

    private final AlunoRepository alunoRepository;
    private final MlClientPort mlClientPort;

    public ClassificarCompetenciasUseCase(AlunoRepository alunoRepository, MlClientPort mlClientPort) {
        this.alunoRepository = alunoRepository;
        this.mlClientPort = mlClientPort;
    }

    public Resposta executar(Comando comando, AfAuthService.Principal principal, String requestId) {
        if (comando.alunoId() == null || comando.alunoId() <= 0) {
            throw new AfApiException(400, "ALUNO_ID_INVALIDO", "alunoId deve ser um inteiro positivo");
        }
        if (principal.alunoId() == null || !principal.alunoId().equals(comando.alunoId())) {
            throw new AfApiException(403, "ACESSO_NEGADO", "Usuário não autorizado para este aluno");
        }
        if (!principal.hasScope(SCOPE_CLASSIFY)) {
            throw new AfApiException(403, "ESCOPO_INSUFICIENTE", "A credencial não permite classificar competências");
        }
        validarCompetencias(comando.competencias());

        if (!alunoRepository.existsById(comando.alunoId())) {
            throw new AfApiException(404, "ALUNO_NAO_ENCONTRADO", "Aluno não encontrado");
        }

        MlClientPort.ResultadoMl resultado = mlClientPort.classificar(comando.competencias(), requestId);
        return new Resposta(comando.alunoId(), resultado.modeloVersao(), resultado.classificacoes());
    }

    private void validarCompetencias(List<MlClientPort.CompetenciaEntrada> competencias) {
        if (competencias == null || competencias.isEmpty() || competencias.size() > 50) {
            throw new AfApiException(
                    422,
                    "COMPETENCIAS_INVALIDAS",
                    "Informe entre 1 e 50 competências",
                    List.of(new ProblemResponse.Violation("competencias", "TAMANHO_INVALIDO"))
            );
        }

        List<ProblemResponse.Violation> violations = new ArrayList<>();
        Set<String> vistos = new HashSet<>();

        for (int i = 0; i < competencias.size(); i++) {
            MlClientPort.CompetenciaEntrada item = competencias.get(i);
            if (item == null) {
                violations.add(new ProblemResponse.Violation("competencias[" + i + "]", "OBJETO_INVALIDO"));
                continue;
            }
            String codigo = item.codigo();
            if (codigo == null || !CODIGO_PATTERN.matcher(codigo).matches()) {
                violations.add(new ProblemResponse.Violation("competencias[" + i + "].codigo", "FORMATO_INVALIDO"));
            } else if (!vistos.add(codigo)) {
                violations.add(new ProblemResponse.Violation("competencias[" + i + "].codigo", "CODIGO_DUPLICADO"));
            }

            Double pontuacao = item.pontuacao();
            if (pontuacao == null || !Double.isFinite(pontuacao) || pontuacao < 0.0 || pontuacao > 100.0) {
                violations.add(new ProblemResponse.Violation("competencias[" + i + "].pontuacao", "FORA_DO_INTERVALO"));
            }
        }

        if (!violations.isEmpty()) {
            throw new AfApiException(422, "COMPETENCIAS_INVALIDAS", "Verifique os valores das competências", violations);
        }
    }
}
