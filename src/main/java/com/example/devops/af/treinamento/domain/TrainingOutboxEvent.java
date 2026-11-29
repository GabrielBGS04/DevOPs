package com.example.devops.af.treinamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "af_training_outbox")
public class TrainingOutboxEvent {

    @Id
    private UUID eventId;

    @Column(nullable = false)
    private UUID jobId;

    @Column(nullable = false)
    private UUID correlationId;

    @Column(nullable = false, length = 64)
    private String routingKey;

    @Column(nullable = false, length = 2000)
    private String payloadJson;

    @Column(nullable = false)
    private boolean publicado;

    @Column(nullable = false)
    private Instant criadoEm;

    private Instant publicadoEm;

    protected TrainingOutboxEvent() {
    }

    public TrainingOutboxEvent(UUID eventId, UUID jobId, UUID correlationId,
                               String routingKey, String payloadJson, Instant agora) {
        this.eventId = eventId;
        this.jobId = jobId;
        this.correlationId = correlationId;
        this.routingKey = routingKey;
        this.payloadJson = payloadJson;
        this.publicado = false;
        this.criadoEm = agora;
    }

    public void marcarPublicado(Instant agora) {
        this.publicado = true;
        this.publicadoEm = agora;
    }

    public UUID getEventId() { return eventId; }
    public UUID getJobId() { return jobId; }
    public UUID getCorrelationId() { return correlationId; }
    public String getRoutingKey() { return routingKey; }
    public String getPayloadJson() { return payloadJson; }
    public boolean isPublicado() { return publicado; }
    public Instant getCriadoEm() { return criadoEm; }
    public Instant getPublicadoEm() { return publicadoEm; }
}