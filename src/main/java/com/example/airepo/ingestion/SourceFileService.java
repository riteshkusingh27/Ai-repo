package com.example.airepo.ingestion;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
class SourceFileService {

    private final JdbcClient jdbc;

    SourceFileService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    SourceFile save(UUID snapshot, String path, String language, String content, byte[] bytes) {
        UUID id = jdbc.sql("""
                INSERT INTO source_files (id, snapshot_id, path, language, content_hash, content, size_bytes)
                VALUES (:id, :snapshot, :path, :language, :hash, :content, :size)
                ON CONFLICT (snapshot_id, path) DO UPDATE SET content_hash = EXCLUDED.content_hash,
                    language = EXCLUDED.language, content = EXCLUDED.content, size_bytes = EXCLUDED.size_bytes
                RETURNING id
                """)
                .param("id", UUID.randomUUID()).param("snapshot", snapshot).param("path", path)
                .param("language", language).param("hash", ContentHash.sha256(bytes))
                .param("content", content).param("size", bytes.length)
                .query(UUID.class).single();
        return new SourceFile(id, path, language, content);
    }
}
