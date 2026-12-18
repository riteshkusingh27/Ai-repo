package com.example.airepo.chunking;

import com.example.airepo.ingestion.SourceFile;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CodeChunkerTests {

    @Test
    void preservesFormattingAndPhysicalLinesAcrossOverlappingChunks() {
        var chunker = new LineBasedChunker(new ChunkingProperties(64, 1));
        String line = "  " + "a".repeat(23) + "\r\n";
        var chunks = chunker.chunk(file("Python", line.repeat(3) + " tail"));

        assertThat(chunks).hasSize(2);
        assertThat(chunks.getFirst().content()).isEqualTo(line.repeat(2));
        assertThat(chunks.getFirst().endLine()).isEqualTo(2);
        assertThat(chunks.getLast().startLine()).isEqualTo(2);
        assertThat(chunks.getLast().endLine()).isEqualTo(4);
        assertThat(chunks.getLast().content()).endsWith(" tail");
    }

    @Test
    void splitsAnOversizedPhysicalLineAndSkipsEmptyInput() {
        var chunker = new LineBasedChunker(new ChunkingProperties(64, 0));
        assertThat(chunker.chunk(file("Python", "  \n"))).isEmpty();
        assertThat(chunker.chunk(file("Python", "a".repeat(100)))).hasSize(2)
                .allSatisfy(chunk -> {
                    assertThat(chunk.content().length()).isLessThanOrEqualTo(64);
                    assertThat(chunk.startLine()).isEqualTo(1);
                    assertThat(chunk.endLine()).isEqualTo(1);
                });
    }

    @Test
    void identifiesJavaMethodsAndKeepsFallbackForInvalidFiles() {
        var lines = new LineBasedChunker(new ChunkingProperties(128, 0));
        var java = new JavaCodeChunker(lines);
        var code = file("Java", """
                class Order {
                    void create() {
                        validate();
                    }
                }
                """);
        assertThat(java.chunk(code)).anySatisfy(chunk -> {
            assertThat(chunk.className()).isEqualTo("Order");
            assertThat(chunk.symbolName()).isEqualTo("create");
            assertThat(chunk.startLine()).isEqualTo(2);
            assertThat(chunk.endLine()).isEqualTo(4);
        });
        var invalid = file("Java", "class {");
        assertThat(java.chunk(invalid)).isEqualTo(lines.chunk(invalid));
    }

    private static SourceFile file(String language, String content) {
        return new SourceFile(UUID.randomUUID(), "example", language, content);
    }
}
