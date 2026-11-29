package com.example.devops.af.treinamento.application;

import com.example.devops.af.treinamento.adapter.TrainingOutboxRepository;
import com.example.devops.af.treinamento.domain.TrainingOutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;

@Component
public class TrainingSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(TrainingSyncScheduler.class);

    private final TrainingOutboxRepository outboxRepository;
    private final TrainingBrokerPort brokerPort;
    private final TreinamentoService treinamentoService;
    private final boolean enabled;

    public TrainingSyncScheduler(
            TrainingOutboxRepository outboxRepository,
            TrainingBrokerPort brokerPort,
            TreinamentoService treinamentoService,
            @Value("${af.training.dispatch.enabled:true}") boolean enabled) {
        this.outboxRepository = outboxRepository;
        this.brokerPort = brokerPort;
        this.treinamentoService = treinamentoService;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${af.training.intervalo-ms:2000}", initialDelayString = "${af.training.intervalo-ms:2000}")
    public void executarCiclo() {
        if (enabled) {
            despacharOutbox();
            consumirStatus();
        }
    }

    public int despacharOutbox() {
        int enviados = 0;
        for (TrainingOutboxEvent evento : outboxRepository.findTop50ByPublicadoFalseOrderByCriadoEmAsc()) {
            try {
                brokerPort.publicarSolicitacao(
                        evento.getRoutingKey(),
                        evento.getEventId().toString(),
                        evento.getCorrelationId().toString(),
                        evento.getPayloadJson()
                );
                evento.marcarPublicado(Instant.now());
                outboxRepository.save(evento);
                enviados++;
            } catch (IOException | RuntimeException e) {
                log.warn("Evento de treinamento permanece na outbox eventId={} causa={}", evento.getEventId(), e.getMessage());
            }
        }
        return enviados;
    }

    public int consumirStatus() {
        try {
            return brokerPort.consumirStatusDisponiveis(50, treinamentoService::aplicarEventoStatus).size();
        } catch (IOException | RuntimeException e) {
            log.warn("Falha ao consultar fila de status de treinamento causa={}", e.getMessage());
            return 0;
        }
    }
}