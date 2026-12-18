package com.example.airepo.indexing;

import com.example.airepo.repository.RepositoryService;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
class IndexingService {

    private final RepositoryService repositories;
    private final IndexingJobStore jobs;

    IndexingService(RepositoryService repositories, IndexingJobStore jobs) {
        this.repositories = repositories;
        this.jobs = jobs;
    }

    IndexingStatusResponse enqueue(UUID repository) {
        repositories.get(repository);
        return jobs.enqueue(repository);
    }

    IndexingStatusResponse latest(UUID repository) {
        repositories.get(repository);
        return jobs.latest(repository);
    }
}
