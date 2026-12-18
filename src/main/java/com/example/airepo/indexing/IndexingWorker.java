package com.example.airepo.indexing;

import com.example.airepo.ai.ModelAccessException;
import com.example.airepo.chunking.ChunkService;
import com.example.airepo.github.GitHubClient;
import com.example.airepo.github.GitHubException;
import com.example.airepo.ingestion.RepositoryIngestionService;
import com.example.airepo.repository.GitHubRepositoryUrl;
import com.example.airepo.search.EmbeddingIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "askrepo.worker.enabled", havingValue = "true", matchIfMissing = true)
class IndexingWorker {

    private static final Logger LOG = LoggerFactory.getLogger(IndexingWorker.class);

    private final IndexingJobStore jobs;
    private final JdbcClient jdbc;
    private final GitHubClient github;
    private final RepositoryIngestionService ingestion;
    private final ChunkService chunks;
    private final EmbeddingIndex embeddings;

    IndexingWorker(IndexingJobStore jobs, JdbcClient jdbc, GitHubClient github,
                   RepositoryIngestionService ingestion, ChunkService chunks, EmbeddingIndex embeddings) {
        this.jobs = jobs;
        this.jdbc = jdbc;
        this.github = github;
        this.ingestion = ingestion;
        this.chunks = chunks;
        this.embeddings = embeddings;
    }

    @Scheduled(fixedDelayString = "${askrepo.worker.delay-ms:1000}")
    void poll() {
        jobs.claim().ifPresent(this::process);
    }

    private void process(IndexingJob job) {
        try {
            var repository = jdbc.sql("SELECT owner, name FROM repositories WHERE id = :repository")
                    .param("repository", job.repositoryId())
                    .query((row, number) -> new GitHubRepositoryUrl(row.getString(1), row.getString(2))).optional();
            if (repository.isEmpty()) {
                return;
            }
            var git = github.resolve(repository.get());
            var snapshot = jobs.snapshot(job, git);
            if (!embeddings.ready(snapshot.id())) {
                int processed = 0;
                int skipped = 0;
                if (!snapshot.status().equals("READY") && !snapshot.status().equals("INGESTED")) {
                    var result = ingestion.ingest(snapshot.id(), repository.get(), git, () -> jobs.renew(job));
                    processed = result.files().size();
                    skipped = result.skipped();
                    jobs.progress(job, "CHUNKING", processed, skipped);
                    for (var file : result.files()) {
                        jobs.renew(job);
                        chunks.generate(file);
                    }
                    jobs.markIngested(job, snapshot.id());
                }
                jobs.progress(job, "EMBEDDING", processed, skipped);
                embeddings.index(snapshot.id(), () -> jobs.renew(job));
            }
            jobs.complete(job, snapshot.id(), IndexingStatus.READY, embeddings.modelKey());
        } catch (IndexingJobStore.LostClaim exception) {
            LOG.debug("Indexing lease expired for job {}.", job.id());
        } catch (ModelAccessException exception) {
            jobs.fail(job, exception.getReason(), exception.isRetryable());
        } catch (GitHubException exception) {
            jobs.fail(job, exception.getMessage(), exception.isRetryable());
        } catch (IllegalArgumentException exception) {
            jobs.fail(job, exception.getMessage(), false);
        } catch (RuntimeException exception) {
            LOG.warn("Indexing job {} failed with {}.", job.id(), exception.getClass().getSimpleName());
            jobs.fail(job, "Indexing failed unexpectedly.", true);
        }
    }
}
