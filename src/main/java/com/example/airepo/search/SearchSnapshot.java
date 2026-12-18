package com.example.airepo.search;

import java.util.UUID;

public record SearchSnapshot(UUID id, UUID repositoryId, String owner, String repositoryName, String commitSha) {}
