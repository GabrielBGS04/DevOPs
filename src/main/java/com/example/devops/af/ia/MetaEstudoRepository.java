package com.example.devops.af.ia;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface MetaEstudoRepository extends JpaRepository<MetaEstudo, UUID> {
    Optional<MetaEstudo> findByAcaoId(UUID acaoId);
}
