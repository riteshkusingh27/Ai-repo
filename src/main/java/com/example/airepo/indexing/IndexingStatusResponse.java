package com.example.airepo.indexing;

import java.time.Instant;
import java.util.UUID;

public record IndexingStatusResponse(UUID jobId, UUID repositoryId, UUID snapshotId, IndexingStatus status,
                                     String stage, int attempts, int processedFiles, int skippedFiles,
                                     String error, Instant createdAt, Instant startedAt, Instant finishedAt) {}
