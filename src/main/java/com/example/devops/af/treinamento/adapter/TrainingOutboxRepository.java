package com.example.devops.af.treinamento.adapter;

import com.example.devops.af.treinamento.domain.TrainingOutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TrainingOutboxRepository extends JpaRepository<TrainingOutboxEvent, UUID> {
    List<TrainingOutboxEvent> findTop50ByPublicadoFalseOrderByCriadoEmAsc();
}