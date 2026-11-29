package com.example.devops.af.treinamento.adapter;

import com.example.devops.af.treinamento.domain.TrainingJob;
import com.example.devops.af.treinamento.domain.TrainingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TrainingJobRepository extends JpaRepository<TrainingJob, UUID> {
    Optional<TrainingJob> findBySolicitanteSubAndIdempotencyKey(String solicitanteSub, String idempotencyKey);
    Optional<TrainingJob> findByIdAndSolicitanteSub(UUID id, String solicitanteSub);
    Page<TrainingJob> findBySolicitanteSub(String solicitanteSub, Pageable pageable);
    Page<TrainingJob> findBySolicitanteSubAndStatus(String solicitanteSub, TrainingStatus status, Pageable pageable);
}