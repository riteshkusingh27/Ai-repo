package com.example.airepo.repository;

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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "ASKREPO_RUN_DB_TESTS", matches = "true")
@Transactional
class PostgresRepositoryTests {

    @Autowired
    private RepositoryService service;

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
    void migratesTheIndexingSchemaAndStoresNormalizedRepositories() {
        assertThat(jdbc.sql("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = current_schema()
                """).query(String.class).list())
                .contains("repositories", "repository_snapshots", "source_files", "code_chunks", "indexing_jobs");
        assertThat(jdbc.sql("SELECT name FROM pg_available_extensions WHERE name = 'vector'")
                .query(String.class).single()).isEqualTo("vector");

        var saved = service.register("https://github.com/askrepo-integration/schema-check.git");
        assertThat(service.get(saved.id()).url()).isEqualTo("https://github.com/askrepo-integration/schema-check");
        assertThat(service.list()).extracting(RepositoryResponse::id).contains(saved.id());

        service.delete(saved.id());
        assertThat(service.list()).extracting(RepositoryResponse::id).doesNotContain(saved.id());
    }
}
