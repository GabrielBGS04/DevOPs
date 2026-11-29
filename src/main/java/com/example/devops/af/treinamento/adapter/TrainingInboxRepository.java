package com.example.devops.af.treinamento.adapter;

import com.example.devops.af.treinamento.domain.TrainingInboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TrainingInboxRepository extends JpaRepository<TrainingInboxEvent, UUID> {
    List<TrainingInboxEvent> findByJobIdAndAplicadoFalseOrderByRevisionAsc(UUID jobId);
}