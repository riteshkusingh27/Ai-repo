package com.example.airepo.indexing;

import com.example.airepo.github.GitHubClient;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
class IndexingJobStore {

    private final JdbcClient jdbc;
    private final IndexingProperties properties;

    IndexingJobStore(JdbcClient jdbc, IndexingProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    @Transactional
    public IndexingStatusResponse enqueue(UUID repository) {
        jdbc.sql("""
                INSERT INTO indexing_jobs (id, repository_id)
                VALUES (:id, :repository) ON CONFLICT DO NOTHING
                """).param("id", UUID.randomUUID()).param("repository", repository).update();
        return latest(repository);
    }

    IndexingStatusResponse latest(UUID repository) {
        return jdbc.sql("""
                SELECT * FROM indexing_jobs WHERE repository_id = :repository
                ORDER BY (status IN ('PENDING', 'RUNNING')) DESC, created_at DESC, id DESC LIMIT 1
                """).param("repository", repository).query(IndexingJobStore::status).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Repository has no indexing job."));
    }

    @Transactional
    public Optional<IndexingJob> claim() {
        var exhausted = jdbc.sql("""
                UPDATE indexing_jobs SET status = 'FAILED', stage = 'FAILED', claim_token = NULL,
                    lease_expires_at = NULL, finished_at = CURRENT_TIMESTAMP, last_error = 'Worker lease expired.'
                WHERE status = 'RUNNING' AND lease_expires_at <= CURRENT_TIMESTAMP AND attempts >= :max
                RETURNING repository_id
                """).param("max", properties.maxAttempts()).query(UUID.class).list();
        for (UUID repository : exhausted) {
            updateRepositoryAfterFailure(repository);
        }

        UUID token = UUID.randomUUID();
        var claimed = jdbc.sql("""
                WITH available AS (
                    SELECT id FROM indexing_jobs
                    WHERE attempts < :max AND ((status = 'PENDING' AND next_attempt_at <= CURRENT_TIMESTAMP)
                        OR (status = 'RUNNING' AND lease_expires_at <= CURRENT_TIMESTAMP))
                    ORDER BY next_attempt_at, created_at, id
                    LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE indexing_jobs j SET status = 'RUNNING', stage = 'DISCOVERY',
                    attempts = j.attempts + 1, started_at = COALESCE(started_at, CURRENT_TIMESTAMP),
                    claim_token = :token, lease_expires_at = CURRENT_TIMESTAMP + :lease * INTERVAL '1 second'
                FROM available WHERE j.id = available.id
                RETURNING j.id, j.repository_id, j.attempts
                """).param("max", properties.maxAttempts()).param("token", token)
                .param("lease", properties.lease().toSeconds())
                .query((row, number) -> new IndexingJob(row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), token, row.getInt(3))).optional();
        claimed.ifPresent(job -> setRepositoryStatus(job.repositoryId(), "INDEXING"));
        return claimed;
    }

    void renew(IndexingJob job) {
        requireClaim(jdbc.sql("""
                UPDATE indexing_jobs SET lease_expires_at = CURRENT_TIMESTAMP + :lease * INTERVAL '1 second'
                WHERE id = :job AND claim_token = :token AND lease_expires_at > CURRENT_TIMESTAMP
                """).param("lease", properties.lease().toSeconds())
                .param("job", job.id()).param("token", job.token()).update());
    }

    @Transactional
    public SnapshotState snapshot(IndexingJob job, GitHubClient.Snapshot git) {
        renew(job);
        var snapshot = jdbc.sql("""
                INSERT INTO repository_snapshots (id, repository_id, commit_sha, branch)
                VALUES (:id, :repository, :commit, :branch)
                ON CONFLICT (repository_id, commit_sha) DO UPDATE SET branch = EXCLUDED.branch
                RETURNING id, status
                """).param("id", UUID.randomUUID()).param("repository", job.repositoryId())
                .param("commit", git.commitSha()).param("branch", git.branch())
                .query((row, number) -> new SnapshotState(row.getObject("id", UUID.class), row.getString("status")))
                .single();
        jdbc.sql("""
                UPDATE indexing_jobs SET snapshot_id = :snapshot, stage = 'INGESTION'
                WHERE id = :job AND claim_token = :token
                """).param("snapshot", snapshot.id()).param("job", job.id()).param("token", job.token()).update();
        return snapshot;
    }

    void progress(IndexingJob job, String stage, int processed, int skipped) {
        requireClaim(jdbc.sql("""
                UPDATE indexing_jobs SET stage = :stage, processed_files = :processed, skipped_files = :skipped
                WHERE id = :job AND claim_token = :token AND lease_expires_at > CURRENT_TIMESTAMP
                """).param("stage", stage).param("processed", processed).param("skipped", skipped)
                .param("job", job.id()).param("token", job.token()).update());
    }

    @Transactional
    public void markIngested(IndexingJob job, UUID snapshot) {
        renew(job);
        jdbc.sql("""
                UPDATE repository_snapshots SET status = 'INGESTED' WHERE id = :snapshot AND status <> 'READY'
                """).param("snapshot", snapshot).update();
    }

    @Transactional
    public void complete(IndexingJob job, UUID snapshot, IndexingStatus status, String embeddingModel) {
        renew(job);
        jdbc.sql("""
                UPDATE repository_snapshots SET status = :status,
                    embedding_model = :model,
                    ready_at = CASE WHEN :status = 'READY' THEN COALESCE(ready_at, CURRENT_TIMESTAMP) END
                WHERE id = :snapshot
                """).param("status", status.name()).param("snapshot", snapshot)
                .param("model", embeddingModel, java.sql.Types.VARCHAR).update();
        jdbc.sql("""
                UPDATE indexing_jobs SET status = :status, stage = 'COMPLETE', finished_at = CURRENT_TIMESTAMP,
                    claim_token = NULL, lease_expires_at = NULL, last_error = NULL WHERE id = :job
                """).param("status", status.name()).param("job", job.id()).update();
        setRepositoryStatus(job.repositoryId(), status.name());
    }

    @Transactional
    public void fail(IndexingJob job, String reason, boolean retryable) {
        boolean requeue = retryable && job.attempts() < properties.maxAttempts();
        int updated = jdbc.sql("""
                UPDATE indexing_jobs SET status = :status, stage = :stage, last_error = :error,
                    next_attempt_at = CURRENT_TIMESTAMP + :delay * INTERVAL '1 second',
                    finished_at = CASE WHEN :status = 'FAILED' THEN CURRENT_TIMESTAMP END,
                    claim_token = NULL, lease_expires_at = NULL
                WHERE id = :job AND claim_token = :token AND lease_expires_at > CURRENT_TIMESTAMP
                """)
                .param("status", requeue ? "PENDING" : "FAILED")
                .param("stage", requeue ? "RETRY_WAIT" : "FAILED")
                .param("error", reason).param("delay", 5 * (1 << (job.attempts() - 1)))
                .param("job", job.id()).param("token", job.token()).update();
        if (updated == 1 && !requeue) {
            updateRepositoryAfterFailure(job.repositoryId());
        }
    }

    private void updateRepositoryAfterFailure(UUID id) {
        jdbc.sql("""
                UPDATE repositories SET status = CASE WHEN EXISTS (
                    SELECT 1 FROM repository_snapshots WHERE repository_id = :id AND status = 'READY'
                ) THEN 'READY' ELSE 'FAILED' END WHERE id = :id
                """).param("id", id).update();
    }

    private void setRepositoryStatus(UUID id, String status) {
        jdbc.sql("UPDATE repositories SET status = :status WHERE id = :id")
                .param("id", id).param("status", status).update();
    }

    private static void requireClaim(int updated) {
        if (updated != 1) {
            throw new LostClaim();
        }
    }

    private static IndexingStatusResponse status(ResultSet row, int number) throws SQLException {
        return new IndexingStatusResponse(row.getObject("id", UUID.class), row.getObject("repository_id", UUID.class),
                row.getObject("snapshot_id", UUID.class), IndexingStatus.valueOf(row.getString("status")),
                row.getString("stage"), row.getInt("attempts"), row.getInt("processed_files"),
                row.getInt("skipped_files"), row.getString("last_error"), instant(row, "created_at"),
                instant(row, "started_at"), instant(row, "finished_at"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    record SnapshotState(UUID id, String status) {}
    static class LostClaim extends RuntimeException {}
}
