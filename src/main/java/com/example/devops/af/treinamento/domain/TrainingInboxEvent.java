package com.example.devops.af.treinamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "af_training_inbox")
public class TrainingInboxEvent {

    @Id
    private UUID eventId;

    @Column(nullable = false)
    private UUID jobId;

    @Column(nullable = false)
    private int revision;

    @Column(nullable = false, length = 2000)
    private String payloadJson;

    @Column(nullable = false)
    private boolean aplicado;

    @Column(nullable = false)
    private Instant recebidoEm;

    protected TrainingInboxEvent() {
    }

    public TrainingInboxEvent(UUID eventId, UUID jobId, int revision,
                              String payloadJson, boolean aplicado, Instant agora) {
        this.eventId = eventId;
        this.jobId = jobId;
        this.revision = revision;
        this.payloadJson = payloadJson;
        this.aplicado = aplicado;
        this.recebidoEm = agora;
    }

    public void marcarAplicado() {
        this.aplicado = true;
    }

    public UUID getEventId() { return eventId; }
    public UUID getJobId() { return jobId; }
    public int getRevision() { return revision; }
    public String getPayloadJson() { return payloadJson; }
    public boolean isAplicado() { return aplicado; }
    public Instant getRecebidoEm() { return recebidoEm; }
}