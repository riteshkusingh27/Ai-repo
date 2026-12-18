package com.example.airepo.search;

import com.example.airepo.ai.EmbeddingService;
import com.example.airepo.ai.ModelProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

@Service
class SemanticSearchService {

    private final JdbcClient jdbc;
    private final EmbeddingService embeddings;
    private final ModelProperties model;

    SemanticSearchService(JdbcClient jdbc, EmbeddingService embeddings, ModelProperties model) {
        this.jdbc = jdbc;
        this.embeddings = embeddings;
        this.model = model;
    }

    List<SearchResult> search(SearchSnapshot snapshot, String question, int limit) {
        float[] vector = embeddings.embed(question);
        int dimensions = model.dimensions();
        String sql = """
                SELECT c.id, f.path, c.content, c.start_line, c.end_line, c.class_name, c.symbol_name,
                    CAST(e.embedding AS vector(%d)) <=> CAST(:embedding AS vector(%d)) AS distance
                FROM code_embeddings e
                JOIN code_chunks c ON c.id = e.chunk_id AND c.content_hash = e.content_hash
                JOIN source_files f ON f.id = c.source_file_id
                WHERE f.snapshot_id = :snapshot AND e.model_key = :model AND e.dimensions = %d
                ORDER BY distance LIMIT :limit
                """.formatted(dimensions, dimensions, dimensions);
        return jdbc.sql(sql).param("embedding", VectorLiteral.encode(vector)).param("snapshot", snapshot.id())
                .param("model", model.modelKey()).param("limit", limit)
                .query((row, number) -> {
                    double distance = row.getDouble("distance");
                    return result(row, distance, 1.0 - distance, null);
                }).list();
    }

    static SearchResult result(ResultSet row, Double distance, Double similarity, Double keywordScore) throws SQLException {
        return new SearchResult(row.getObject("id", UUID.class), row.getString("path"), row.getString("content"),
                row.getInt("start_line"), row.getInt("end_line"), row.getString("class_name"),
                row.getString("symbol_name"), distance, similarity, keywordScore, null);
    }
}
