package com.example.devops.af.ia;

import com.example.devops.af.shared.AfApiException;
import com.example.devops.curso.application.CursoService;
import com.example.devops.repository.AlunoRepository;
import com.example.devops.service.RecursoNaoEncontradoException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AfIaService {
    static final String TIPO = "REGISTRAR_META_ESTUDO";

    public record CursoContexto(Long cursoId, String nome) { }
    public record Contexto(long alunoId, List<Long> cursosConcluidosIds, List<CursoContexto> cursos) { }
    record Comando(UUID acaoId, long versao, long alunoId, long cursoId, Instant expiraEm) { }
    public record Resultado(UUID metaId) { }

    private final AlunoRepository alunos;
    private final CursoService cursos;
    private final MetaEstudoRepository metas;
    private final TransactionTemplate transacao;

    public AfIaService(AlunoRepository alunos, CursoService cursos, MetaEstudoRepository metas,
                       PlatformTransactionManager gerenciador) {
        this.alunos = alunos;
        this.cursos = cursos;
        this.metas = metas;
        this.transacao = new TransactionTemplate(gerenciador);
    }

    @Transactional(readOnly = true)
    public Contexto consultarContexto(long alunoId) {
        var aluno = alunos.findById(alunoId).orElseThrow(AfIaService::alunoNaoEncontrado);
        List<CursoContexto> catalogo = cursos.listar().stream()
                .map(curso -> new CursoContexto(curso.getId(), curso.getNome()))
                .sorted(Comparator.comparing(CursoContexto::cursoId)).toList();
        Map<String, List<CursoContexto>> cursosPorNome = catalogo.stream()
                .collect(Collectors.groupingBy(CursoContexto::nome));
        var identificados = aluno.getCursosConcluidos();
        var concluidos = new TreeSet<>(identificados.keySet());
        for (String nome : aluno.getHistorico().keySet()) {
            if (!identificados.containsValue(nome)) {
                var candidatos = cursosPorNome.getOrDefault(nome, List.of());
                if (candidatos.size() == 1) {
                    concluidos.add(candidatos.get(0).cursoId());
                }
            }
        }
        return new Contexto(alunoId, List.copyOf(concluidos), catalogo);
    }

    Resultado registrarMeta(String titular, Comando comando, String fingerprint) {
        try {
            return transacao.execute(status -> registrarNaTransacao(titular, comando, fingerprint));
        } catch (DataIntegrityViolationException e) {
            // A restrição única também protege contra a mesma ação remetida para alunos diferentes.
            MetaEstudo gravada = metas.findByAcaoId(comando.acaoId()).orElseThrow(() -> e);
            return validarRepeticao(gravada, titular, comando, fingerprint);
        }
    }

    private Resultado registrarNaTransacao(String titular, Comando comando, String fingerprint) {
        alunos.buscarParaRegistrarMeta(comando.alunoId()).orElseThrow(AfIaService::alunoNaoEncontrado);
        var gravada = metas.findByAcaoId(comando.acaoId());
        if (gravada.isPresent()) {
            return validarRepeticao(gravada.get(), titular, comando, fingerprint);
        }
        Instant agora = Instant.now();
        if (!agora.isBefore(comando.expiraEm())) {
            throw new AfApiException(409, "ACAO_EXPIRADA", "A autorização da ação expirou");
        }
        try {
            cursos.buscarPorId(comando.cursoId());
        } catch (RecursoNaoEncontradoException e) {
            throw new AfApiException(404, "CURSO_NAO_ENCONTRADO", "Curso não encontrado");
        }
        MetaEstudo meta = metas.saveAndFlush(new MetaEstudo(comando, titular, fingerprint, agora));
        return new Resultado(meta.metaId());
    }

    private Resultado validarRepeticao(MetaEstudo gravada, String titular, Comando comando, String fingerprint) {
        if (!gravada.titular().equals(titular) || gravada.alunoId() != comando.alunoId()) {
            throw AfIaCredenciais.acessoNegado();
        }
        if (!gravada.fingerprint().equals(fingerprint)) {
            throw new AfApiException(409, "IDEMPOTENCIA_CONFLITANTE", "A ação já foi executada com outros dados");
        }
        return new Resultado(gravada.metaId());
    }

    private static AfApiException alunoNaoEncontrado() {
        return new AfApiException(404, "ALUNO_NAO_ENCONTRADO", "Aluno não encontrado");
    }
}
