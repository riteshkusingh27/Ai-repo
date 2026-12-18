package com.example.airepo.chat;

import com.example.airepo.repository.RepositoryService;
import com.example.airepo.search.SearchSnapshot;
import com.example.airepo.search.SearchSnapshotResolver;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
class ConversationService {

    private final JdbcClient jdbc;
    private final RepositoryService repositories;
    private final SearchSnapshotResolver snapshots;

    ConversationService(JdbcClient jdbc, RepositoryService repositories, SearchSnapshotResolver snapshots) {
        this.jdbc = jdbc;
        this.repositories = repositories;
        this.snapshots = snapshots;
    }

    @Transactional
    public ConversationResponse create(UUID repository, String requestedTitle) {
        var active = snapshots.active(repository);
        String title = requestedTitle == null || requestedTitle.isBlank() ? "New conversation" : requestedTitle.strip();
        return jdbc.sql("""
                INSERT INTO conversations (id, repository_id, snapshot_id, title)
                VALUES (:id, :repo, :snapshot, :title) RETURNING *
                """).param("id", UUID.randomUUID()).param("repo", repository).param("snapshot", active.id())
                .param("title", title).query(ConversationService::response).single();
    }

    public List<ConversationResponse> list(UUID repository) {
        repositories.get(repository);
        return jdbc.sql("""
                SELECT * FROM conversations WHERE repository_id = :repo ORDER BY updated_at DESC, id DESC
                """).param("repo", repository).query(ConversationService::response).list();
    }

    public MessagePage messages(UUID repository, UUID id, long before, int limit) {
        requireConversation(repository, id);
        var rows = jdbc.sql("""
                WITH page AS (
                    SELECT * FROM messages WHERE conversation_id = :conversation AND sequence < :before
                    ORDER BY sequence DESC LIMIT :limit
                )
                SELECT p.sequence, p.role, p.content, p.created_at, s.source_id, s.path, s.start_line,
                    s.end_line, s.commit_sha, s.url
                FROM page p LEFT JOIN message_sources s ON s.message_id = p.id
                ORDER BY p.sequence DESC, s.source_id
                """).param("conversation", id).param("before", before).param("limit", limit + 1)
                .query((row, number) -> new MessageRow(row.getLong("sequence"), row.getString("role"),
                        row.getString("content"), row.getObject("created_at", OffsetDateTime.class), readCitation(row)))
                .list();
        Map<Long, MessageResponse> messages = new LinkedHashMap<>();
        for (MessageRow row : rows) {
            var response = messages.computeIfAbsent(row.sequence(), sequence -> new MessageResponse(sequence,
                    row.role(), row.content(), row.createdAt().toInstant(), new ArrayList<>()));
            if (row.citation() != null) {
                response.sources().add(row.citation());
            }
        }
        List<MessageResponse> page = messages.values().stream().limit(limit).map(message -> new MessageResponse(
                message.sequence(), message.role(), message.content(), message.createdAt(), List.copyOf(message.sources())))
                .toList();
        return new MessagePage(page, messages.size() > limit ? page.getLast().sequence() : null);
    }

    @Transactional
    public void delete(UUID repository, UUID id) {
        repositories.get(repository);
        if (jdbc.sql("DELETE FROM conversations WHERE id = :id AND repository_id = :repo")
                .param("id", id).param("repo", repository).update() == 0) {
            throw missing();
        }
    }

    SearchSnapshot snapshot(UUID repository, UUID id) {
        return snapshots.pinned(repository, requireConversation(repository, id).snapshotId());
    }

    @Transactional
    public void saveTurn(UUID repository, UUID id, String question, ChatResponse answer) {
        requireConversation(repository, id);
        if (jdbc.sql("""
                UPDATE conversations SET updated_at = CURRENT_TIMESTAMP WHERE id = :id AND repository_id = :repo
                """).param("id", id).param("repo", repository).update() == 0) {
            throw missing();
        }
        insertMessage(id, "USER", question);
        UUID assistant = insertMessage(id, "ASSISTANT", answer.answer());
        for (SourceCitation source : answer.sources()) {
            jdbc.sql("""
                    INSERT INTO message_sources (message_id, source_id, path, start_line, end_line, commit_sha, url)
                    VALUES (:message, :source, :path, :start, :end, :commit, :url)
                    """).param("message", assistant).param("source", source.id()).param("path", source.filePath())
                    .param("start", source.startLine()).param("end", source.endLine())
                    .param("commit", source.commitSha()).param("url", source.url()).update();
        }
    }

    private UUID insertMessage(UUID conversation, String role, String content) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO messages (id, conversation_id, role, content) VALUES (:id, :conversation, :role, :content)
                """).param("id", id).param("conversation", conversation).param("role", role).param("content", content)
                .update();
        return id;
    }

    private ConversationResponse requireConversation(UUID repository, UUID id) {
        repositories.get(repository);
        return jdbc.sql("SELECT * FROM conversations WHERE id = :id AND repository_id = :repo")
                .param("id", id).param("repo", repository).query(ConversationService::response).optional()
                .orElseThrow(ConversationService::missing);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found.");
    }

    private static ConversationResponse response(ResultSet row, int number) throws SQLException {
        return new ConversationResponse(row.getObject("id", UUID.class), row.getObject("snapshot_id", UUID.class),
                row.getString("title"), row.getObject("created_at", OffsetDateTime.class).toInstant(),
                row.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    private static SourceCitation readCitation(ResultSet row) throws SQLException {
        String id = row.getString("source_id");
        if (id == null) {
            return null;
        }
        return new SourceCitation(id, row.getString("path"), row.getInt("start_line"), row.getInt("end_line"),
                row.getString("commit_sha"), row.getString("url"));
    }

    private record MessageRow(long sequence, String role, String content, OffsetDateTime createdAt,
                              SourceCitation citation) {}
}
