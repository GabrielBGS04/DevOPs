package com.example.skillpath.ia;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Contrato {
    public static final long MAX_ID = 9_007_199_254_740_991L;
    public static final String META = "REGISTRAR_META_ESTUDO";
    public static final String EFEITO = "Registrar a meta de estudar o curso selecionado";

    private Contrato() { }

    public record Curso(Long cursoId, String nome) { }
    public record Contexto(Long alunoId, List<Long> cursosConcluidosIds, List<Curso> cursos) { }
    public record Fonte(String documentoId, String versao, String trechoId, Integer pagina) { }
    public record Recomendacao(Long cursoId, String justificativa, List<Fonte> fontes) { }
    public record Recomendacoes(String status, List<Recomendacao> recomendacoes) { }
    public record PedidoRecomendacoes(Long alunoId, String objetivo, Integer limite) { }
    public record PedidoPlano(Long alunoId, String objetivo) { }
    public record Parametros(Long cursoId) { }
    public record Proposta(UUID acaoId, int versao, String tipo, Parametros parametros, String efeito,
                           String status, Instant expiraEm) { }
    public record Plano(UUID planoId, List<Proposta> acoes) { }
    public record PedidoDecisao(String decisao, Integer versao) { }
    public record Resultado(UUID metaId) { }
    public record Decidida(UUID acaoId, String status, Resultado resultado) { }
    public record Efeito(UUID acaoId, int versao, Long alunoId, String tipo, Parametros parametros,
                         Instant expiraEm) { }
}
