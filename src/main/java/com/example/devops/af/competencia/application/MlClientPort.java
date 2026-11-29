package com.example.devops.af.competencia.application;

import java.util.List;

public interface MlClientPort {
    record CompetenciaEntrada(String codigo, Double pontuacao) { }
    record ClassificacaoItem(String codigo, String nivel, Double confianca) { }
    record ResultadoMl(String modeloVersao, List<ClassificacaoItem> classificacoes) { }

    ResultadoMl classificar(List<CompetenciaEntrada> competencias, String requestId);
}