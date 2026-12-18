package com.example.airepo.repository;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "repositories")
public class RegisteredRepository {

    @Id
    private UUID id;

    @Column(name = "account_id")
    private UUID accountId;

    private String owner;
    private String name;

    @Column(name = "canonical_url")
    private String canonicalUrl;

    @Enumerated(EnumType.STRING)
    private RepositoryStatus status;

    @Column(name = "created_at")
    private Instant createdAt;

    protected RegisteredRepository() {
    }

    RegisteredRepository(GitHubRepositoryUrl url, UUID accountId) {
        id = UUID.randomUUID();
        this.accountId = accountId;
        owner = url.owner();
        name = url.name();
        canonicalUrl = url.canonicalUrl();
        status = RepositoryStatus.PENDING;
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getOwner() { return owner; }
    public String getName() { return name; }
    public String getCanonicalUrl() { return canonicalUrl; }
    public RepositoryStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
