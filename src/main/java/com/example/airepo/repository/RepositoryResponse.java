package com.example.airepo.repository;

import java.time.Instant;
import java.util.UUID;

public record RepositoryResponse(UUID id, String owner, String name, String url,
                                 RepositoryStatus status, Instant createdAt) {

    static RepositoryResponse from(RegisteredRepository repository) {
        return new RepositoryResponse(repository.getId(), repository.getOwner(), repository.getName(),
                repository.getCanonicalUrl(), repository.getStatus(), repository.getCreatedAt());
    }
}
