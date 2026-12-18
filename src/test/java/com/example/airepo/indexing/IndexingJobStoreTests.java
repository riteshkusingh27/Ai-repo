package com.example.airepo.indexing;

import com.example.airepo.github.GitHubClient;
import com.example.airepo.repository.RepositoryService;
import com.example.airepo.testsupport.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "askrepo.worker.enabled=false")
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "ASKREPO_RUN_DB_TESTS", matches = "true")
@Transactional
class IndexingJobStoreTests {

    @Autowired
    private RepositoryService repositories;

    @Autowired
    private IndexingJobStore jobs;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void signInAsAnAccount() {
        TestAccount.signIn(jdbc);
    }

    @AfterEach
    void clearAccount() {
        TestAccount.clear();
    }

    @Test
    void deduplicatesActiveJobsAndRecoversAnExpiredClaim() {
        var repository = repositories.register("https://github.com/askrepo-integration/indexing-check");
        var queued = jobs.enqueue(repository.id());
        assertThat(jobs.enqueue(repository.id()).jobId()).isEqualTo(queued.jobId());
        IndexingJob original = jobs.claim().orElseThrow();
        assertThat(original.id()).isEqualTo(queued.jobId());

        jdbc.sql("UPDATE indexing_jobs SET lease_expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id = :id")
                .param("id", original.id()).update();

        IndexingJob recovered = jobs.claim().orElseThrow();
        assertThat(recovered.id()).isEqualTo(original.id());
        assertThat(recovered.token()).isNotEqualTo(original.token());
        assertThat(recovered.attempts()).isEqualTo(2);
        assertThatThrownBy(() -> jobs.renew(original)).isInstanceOf(IndexingJobStore.LostClaim.class);

        var git = new GitHubClient.Snapshot("main", "a".repeat(40), "b".repeat(40));
        var snapshot = jobs.snapshot(recovered, git);
        assertThat(jobs.snapshot(recovered, git).id()).isEqualTo(snapshot.id());
        jobs.complete(recovered, snapshot.id(), IndexingStatus.INGESTED, null);
        assertThat(jobs.latest(repository.id()).status()).isEqualTo(IndexingStatus.INGESTED);
    }
}
