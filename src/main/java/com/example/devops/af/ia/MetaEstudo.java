package com.example.devops.af.ia;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "af_meta_estudo")
class MetaEstudo {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID metaId;

    @Column(nullable = false, unique = true)
    private UUID acaoId;

    @Column(nullable = false)
    private long alunoId;

    @Column(nullable = false)
    private long cursoId;

    @Column(nullable = false)
    private long versao;

    @Column(nullable = false, columnDefinition = "text")
    private String titular;

    @Column(nullable = false, length = 43)
    private String fingerprint;

    @Column(nullable = false)
    private Instant criadoEm;

    protected MetaEstudo() {
    }

    MetaEstudo(AfIaService.Comando comando, String titular, String fingerprint, Instant criadoEm) {
        this.acaoId = comando.acaoId();
        this.alunoId = comando.alunoId();
        this.cursoId = comando.cursoId();
        this.versao = comando.versao();
        this.titular = titular;
        this.fingerprint = fingerprint;
        this.criadoEm = criadoEm;
    }

    UUID metaId() {
        return metaId;
    }

    long alunoId() {
        return alunoId;
    }

    String titular() {
        return titular;
    }

    String fingerprint() {
        return fingerprint;
    }
}
