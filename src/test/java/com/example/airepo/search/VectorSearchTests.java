package com.example.airepo.search;

import com.example.airepo.ai.EmbeddingService;
import com.example.airepo.ai.ModelProperties;
import com.example.airepo.chunking.ChunkService;
import com.example.airepo.ingestion.ContentHash;
import com.example.airepo.ingestion.SourceFile;
import com.example.airepo.repository.RepositoryService;
import com.example.airepo.testsupport.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "askrepo.worker.enabled=false")
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "ASKREPO_RUN_DB_TESTS", matches = "true")
@Import(VectorSearchTests.Embeddings.class)
@Transactional
class VectorSearchTests {

    @Autowired private JdbcClient jdbc;
    @Autowired private RepositoryService repositories;
    @Autowired private ChunkService chunks;
    @Autowired private EmbeddingIndex embeddings;
    @Autowired private SearchSnapshotResolver snapshots;
    @Autowired private SemanticSearchService search;

    @BeforeEach
    void signInAsAnAccount() {
        TestAccount.signIn(jdbc);
    }

    @AfterEach
    void clearAccount() {
        TestAccount.clear();
    }

    @Test
    void indexesVectorsIdempotentlyAndSearchesOnlyTheRequestedRepository() {
        var atlas = repositories.register("https://github.com/askrepo-integration/vector-atlas");
        var boreal = repositories.register("https://github.com/askrepo-integration/vector-boreal");
        var first = source(atlas.id(), "Atlas.java", "class Atlas { void verifyProductAvailability() {} }");
        var second = source(boreal.id(), "Boreal.java", "class Boreal { void verifyProductAvailability() {} }");
        embeddings.index(first, () -> {});
        embeddings.index(first, () -> {});
        embeddings.index(second, () -> {});

        assertThat(jdbc.sql("""
                SELECT COUNT(*) FROM code_embeddings e JOIN code_chunks c ON c.id = e.chunk_id
                JOIN source_files f ON c.source_file_id = f.id WHERE f.snapshot_id = :snapshot
                """).param("snapshot", first).query(Long.class).single()).isEqualTo(1L);
        assertThat(search.search(snapshots.active(atlas.id()), "product availability", 5)).singleElement()
                .satisfies(result -> {
                    assertThat(result.filePath()).isEqualTo("Atlas.java");
                    assertThat(result.startLine()).isEqualTo(1);
                    assertThat(result.distance()).isZero();
                    assertThat(result.similarity()).isEqualTo(1.0);
                });
    }

    private UUID source(UUID repository, String path, String content) {
        UUID snapshot = UUID.randomUUID();
        UUID file = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO repository_snapshots(id, repository_id, commit_sha, branch, status, ready_at, embedding_model)
                VALUES (:id, :repo, :sha, 'main', 'READY', CURRENT_TIMESTAMP, :model)
                """).param("id", snapshot).param("repo", repository).param("sha", "1".repeat(40))
                .param("model", embeddings.modelKey()).update();
        jdbc.sql("""
                INSERT INTO source_files(id, snapshot_id, path, language, content_hash, content, size_bytes)
                VALUES (:id, :snapshot, :path, 'Java', :hash, :data, :size)
                """).param("id", file).param("snapshot", snapshot).param("path", path)
                .param("hash", ContentHash.sha256(content)).param("data", content).param("size", content.length()).update();
        chunks.generate(new SourceFile(file, path, "Java", content));
        return snapshot;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Embeddings {
        @Bean
        @Primary
        EmbeddingService testEmbeddings(ModelProperties properties) {
            return inputs -> inputs.stream().map(input -> {
                float[] vector = new float[properties.dimensions()];
                vector[0] = 1;
                return vector;
            }).toList();
        }
    }
}
