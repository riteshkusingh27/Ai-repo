package com.example.airepo.search;

import com.example.airepo.ai.EmbeddingService;
import com.example.airepo.ai.ModelProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

@Service
public class EmbeddingIndex {

    private final JdbcClient jdbc;
    private final EmbeddingService service;
    private final ModelProperties properties;
    private final TransactionTemplate transactions;

    EmbeddingIndex(JdbcClient jdbc, EmbeddingService service, ModelProperties properties,
                   TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.service = service;
        this.properties = properties;
        this.transactions = transactions;
    }

    public String modelKey() {
        return properties.modelKey();
    }

    public boolean ready(UUID snapshot) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM repository_snapshots
                    WHERE id = :snapshot AND status = 'READY' AND embedding_model = :model
                )
                """).param("snapshot", snapshot).param("model", modelKey()).query(Boolean.class).single();
    }

    public void index(UUID snapshot, Runnable assertClaim) {
        while (true) {
            assertClaim.run();
            List<PendingChunk> pending = pending(snapshot);
            if (pending.isEmpty()) {
                return;
            }
            List<float[]> vectors = service.embed(pending.stream().map(PendingChunk::input).toList());
            transactions.executeWithoutResult(status -> {
                assertClaim.run();
                for (int index = 0; index < pending.size(); index++) {
                    store(pending.get(index), vectors.get(index));
                }
            });
        }
    }

    private List<PendingChunk> pending(UUID snapshot) {
        return jdbc.sql("""
                SELECT c.id, c.content_hash, c.content, c.class_name, c.symbol_name, f.path
                FROM code_chunks c JOIN source_files f ON c.source_file_id = f.id
                LEFT JOIN code_embeddings e ON e.chunk_id = c.id AND e.model_key = :model
                WHERE f.snapshot_id = :snapshot AND e.content_hash IS DISTINCT FROM c.content_hash
                ORDER BY c.id LIMIT :batch
                """).param("model", modelKey()).param("snapshot", snapshot).param("batch", properties.batchSize())
                .query((row, number) -> new PendingChunk(row.getObject("id", UUID.class), row.getString("content_hash"),
                        row.getString("path"), row.getString("class_name"), row.getString("symbol_name"),
                        row.getString("content"))).list();
    }

    private void store(PendingChunk chunk, float[] values) {
        jdbc.sql("""
                INSERT INTO code_embeddings (chunk_id, model_key, model_name, model_version, dimensions,
                    content_hash, embedding)
                VALUES (:chunk, :model, :name, :version, :dimensions, :hash, CAST(:embedding AS vector))
                ON CONFLICT (chunk_id, model_key) DO UPDATE SET content_hash = EXCLUDED.content_hash,
                    embedding = EXCLUDED.embedding, created_at = CURRENT_TIMESTAMP
                """).param("chunk", chunk.id()).param("model", modelKey()).param("name", properties.embeddingModel())
                .param("version", properties.embeddingRevision()).param("dimensions", properties.dimensions())
                .param("hash", chunk.hash()).param("embedding", VectorLiteral.encode(values)).update();
    }

    private record PendingChunk(UUID id, String hash, String path, String type, String symbol, String content) {

        String input() {
            String location = String.join(" ", path, type == null ? "" : type, symbol == null ? "" : symbol).strip();
            return location + "\n\n" + content;
        }
    }
}
