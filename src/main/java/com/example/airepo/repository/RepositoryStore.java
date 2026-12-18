package com.example.airepo.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

interface RepositoryStore extends JpaRepository<RegisteredRepository, UUID> {
    Optional<RegisteredRepository> findByIdAndAccountId(UUID id, UUID accountId);
    List<RegisteredRepository> findAllByAccountId(UUID accountId, Sort sort);
}
