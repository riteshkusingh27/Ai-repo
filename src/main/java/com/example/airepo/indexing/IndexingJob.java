package com.example.airepo.indexing;

import java.util.UUID;

record IndexingJob(UUID id, UUID repositoryId, UUID token, int attempts) {}
