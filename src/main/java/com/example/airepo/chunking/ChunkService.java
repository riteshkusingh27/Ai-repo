package com.example.airepo.chunking;

import com.example.airepo.ingestion.SourceFile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.util.UUID;

@Service
public class ChunkService {

    private final JdbcClient jdbc;
    private final CodeChunker chunker;

    ChunkService(JdbcClient jdbc, CodeChunker chunker) {
        this.jdbc = jdbc;
        this.chunker = chunker;
    }

    @Transactional
    public void generate(SourceFile file) {
        var chunks = chunker.chunk(file);
        int ordinal = 0;
        for (CodeChunk chunk : chunks) {
            String identity = file.id() + ":" + ordinal;
            UUID id = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
            jdbc.sql("""
                    INSERT INTO code_chunks (id, source_file_id, ordinal, content, content_hash, start_line,
                        end_line, class_name, symbol_name)
                    VALUES (:id, :file, :ordinal, :content, :hash, :start, :end, :type, :symbol)
                    ON CONFLICT (source_file_id, ordinal) DO UPDATE SET content = EXCLUDED.content,
                        content_hash = EXCLUDED.content_hash, start_line = EXCLUDED.start_line,
                        end_line = EXCLUDED.end_line, class_name = EXCLUDED.class_name, symbol_name = EXCLUDED.symbol_name
                    """)
                    .param("id", id).param("file", file.id()).param("ordinal", ordinal++)
                    .param("content", chunk.content()).param("hash", chunk.contentHash())
                    .param("start", chunk.startLine()).param("end", chunk.endLine())
                    .param("type", chunk.className(), Types.VARCHAR).param("symbol", chunk.symbolName(), Types.VARCHAR)
                    .update();
        }
        jdbc.sql("DELETE FROM code_chunks WHERE source_file_id = :file AND ordinal >= :ordinal")
                .param("file", file.id()).param("ordinal", ordinal).update();
    }
}
