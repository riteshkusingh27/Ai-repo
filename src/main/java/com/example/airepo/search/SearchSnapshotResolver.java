package com.example.airepo.search;

import com.example.airepo.ai.ModelProperties;
import com.example.airepo.repository.RepositoryService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class SearchSnapshotResolver {

    private final JdbcClient jdbc;
    private final RepositoryService repositories;
    private final ModelProperties model;

    SearchSnapshotResolver(JdbcClient jdbc, RepositoryService repositories, ModelProperties model) {
        this.jdbc = jdbc;
        this.repositories = repositories;
        this.model = model;
    }

    public SearchSnapshot pinned(UUID repository, UUID snapshot) {
        var source = repositories.get(repository);
        return jdbc.sql("""
                SELECT commit_sha FROM repository_snapshots
                WHERE id = :snapshot AND repository_id = :repository AND status = 'READY' AND embedding_model = :model
                """).param("snapshot", snapshot).param("repository", repository).param("model", model.modelKey())
                .query(String.class).optional().map(commit -> new SearchSnapshot(snapshot, repository,
                        source.owner(), source.name(), commit))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "The conversation snapshot is unavailable for the configured embedding model."));
    }

    public SearchSnapshot active(UUID repository) {
        var source = repositories.get(repository);
        return jdbc.sql("""
                SELECT id, commit_sha FROM repository_snapshots
                WHERE repository_id = :repository AND status = 'READY' AND embedding_model = :model
                ORDER BY ready_at DESC, created_at DESC, id DESC LIMIT 1
                """).param("repository", repository).param("model", model.modelKey())
                .query((row, number) -> new SearchSnapshot(row.getObject("id", UUID.class), repository,
                        source.owner(), source.name(), row.getString("commit_sha")))
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "The repository has no searchable snapshot for the configured embedding model."));
    }
}
