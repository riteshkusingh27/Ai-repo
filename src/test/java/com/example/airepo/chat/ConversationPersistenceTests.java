package com.example.airepo.chat;

import com.example.airepo.ai.ModelProperties;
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
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "askrepo.worker.enabled=false")
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "ASKREPO_RUN_DB_TESTS", matches = "true")
@Transactional
class ConversationPersistenceTests {

    @Autowired private ConversationService conversations;
    @Autowired private RepositoryService repositories;
    @Autowired private ModelProperties model;
    @Autowired private JdbcClient jdbc;

    @BeforeEach
    void signInAsAnAccount() {
        TestAccount.signIn(jdbc);
    }

    @AfterEach
    void clearAccount() {
        TestAccount.clear();
    }

    @Test
    void pinsSnapshotPersistsSourcesAndPreventsCrossRepositoryAccess() {
        UUID repository = repositories.register("https://github.com/askrepo-integration/conversation").id();
        UUID other = repositories.register("https://github.com/askrepo-integration/other").id();
        UUID snapshot = UUID.randomUUID();
        String commit = "b".repeat(40);
        jdbc.sql("""
                INSERT INTO repository_snapshots(id, repository_id, commit_sha, branch, status, ready_at, embedding_model)
                VALUES (:id, :repo, :commit, 'main', 'READY', CURRENT_TIMESTAMP, :model)
                """).param("id", snapshot).param("repo", repository).param("commit", commit)
                .param("model", model.modelKey()).update();

        UUID conversation = conversations.create(repository, "Order flow").id();
        var source = new SourceCitation("S1", "Order.java", 2, 8, commit,
                "https://github.com/askrepo-integration/conversation/blob/" + commit + "/Order.java#L2-L8");
        conversations.saveTurn(repository, conversation, "How does order creation work?",
                new ChatResponse("It validates orders [S1].", List.of(source)));

        var page = conversations.messages(repository, conversation, Long.MAX_VALUE, 1);
        assertThat(page.messages().getFirst().sources()).containsExactly(source);
        assertThat(conversations.messages(repository, conversation, page.nextBefore(), 2).messages())
                .singleElement().satisfies(message -> assertThat(message.role()).isEqualTo("USER"));
        assertThat(conversations.snapshot(repository, conversation).id()).isEqualTo(snapshot);
        assertThatThrownBy(() -> conversations.messages(other, conversation, Long.MAX_VALUE, 10))
                .isInstanceOf(ResponseStatusException.class);
    }
}
