package com.example.devops.af.treinamento.application;

import java.io.IOException;
import java.util.List;
import java.util.function.Predicate;

public interface TrainingBrokerPort {
    void publicarSolicitacao(String routingKey, String eventId, String correlationId, String payloadJson) throws IOException;
    List<String> consumirStatusDisponiveis(int maxMensagens, Predicate<String> handler) throws IOException;
}