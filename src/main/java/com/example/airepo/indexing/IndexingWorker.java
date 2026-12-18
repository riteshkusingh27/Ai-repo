package com.example.airepo.indexing;

import com.example.airepo.chunking.ChunkService;
import com.example.airepo.github.GitHubClient;
import com.example.airepo.github.GitHubException;
import com.example.airepo.ingestion.RepositoryIngestionService;
import com.example.airepo.repository.GitHubRepositoryUrl;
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

    IndexingWorker(IndexingJobStore jobs, JdbcClient jdbc, GitHubClient github,
                   RepositoryIngestionService ingestion, ChunkService chunks) {
        this.jobs = jobs;
        this.jdbc = jdbc;
        this.github = github;
        this.ingestion = ingestion;
        this.chunks = chunks;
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
            if (snapshot.status().equals("READY") || snapshot.status().equals("INGESTED")) {
                jobs.complete(job, snapshot.id(), IndexingStatus.valueOf(snapshot.status()));
                return;
            }

            var result = ingestion.ingest(snapshot.id(), repository.get(), git, () -> jobs.renew(job));
            jobs.progress(job, "CHUNKING", result.files().size(), result.skipped());
            for (var file : result.files()) {
                jobs.renew(job);
                chunks.generate(file);
            }
            jobs.complete(job, snapshot.id(), IndexingStatus.INGESTED);
        } catch (IndexingJobStore.LostClaim exception) {
            LOG.debug("Indexing lease expired for job {}.", job.id());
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
