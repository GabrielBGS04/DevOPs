package com.example.devops.af.treinamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "af_training_jobs",
        uniqueConstraints = @UniqueConstraint(name = "uk_af_job_idem", columnNames = {"solicitante_sub", "idempotency_key"})
)
public class TrainingJob {

    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID correlationId;

    @Column(name = "solicitante_sub", nullable = false, length = 128)
    private String solicitanteSub;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, length = 64)
    private String datasetId;

    @Column(nullable = false, length = 64)
    private String datasetVersao;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TrainingStatus status;

    @Column(nullable = false)
    private int revision;

    @Column(length = 64)
    private String modeloVersao;

    @Column(length = 64)
    private String falhaCodigo;

    @Column(length = 255)
    private String falhaMensagem;

    @Column(nullable = false)
    private Instant criadoEm;

    @Column(nullable = false)
    private Instant atualizadoEm;

    protected TrainingJob() {
    }

    public TrainingJob(UUID id, UUID correlationId, String solicitanteSub, String idempotencyKey,
                       String datasetId, String datasetVersao, Instant agora) {
        this.id = id;
        this.correlationId = correlationId;
        this.solicitanteSub = solicitanteSub;
        this.idempotencyKey = idempotencyKey;
        this.datasetId = datasetId;
        this.datasetVersao = datasetVersao;
        this.status = TrainingStatus.QUEUED;
        this.revision = 0;
        this.criadoEm = agora;
        this.atualizadoEm = agora;
    }

    public boolean correspondeAoCorpo(String datasetId, String datasetVersao) {
        return this.datasetId.equals(datasetId) && this.datasetVersao.equals(datasetVersao);
    }

    public void aplicarTransicao(TrainingStatus novoStatus, int novaRevisao, String modeloVersao,
                                 String falhaCodigo, String falhaMensagem, Instant agora) {
        this.status = novoStatus;
        this.revision = novaRevisao;
        this.modeloVersao = modeloVersao;
        this.falhaCodigo = falhaCodigo;
        this.falhaMensagem = falhaMensagem;
        this.atualizadoEm = agora;
    }

    public UUID getId() { return id; }
    public UUID getCorrelationId() { return correlationId; }
    public String getSolicitanteSub() { return solicitanteSub; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getDatasetId() { return datasetId; }
    public String getDatasetVersao() { return datasetVersao; }
    public TrainingStatus getStatus() { return status; }
    public int getRevision() { return revision; }
    public String getModeloVersao() { return modeloVersao; }
    public String getFalhaCodigo() { return falhaCodigo; }
    public String getFalhaMensagem() { return falhaMensagem; }
    public Instant getCriadoEm() { return criadoEm; }
    public Instant getAtualizadoEm() { return atualizadoEm; }
}