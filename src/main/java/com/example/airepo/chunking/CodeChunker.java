package com.example.airepo.chunking;

import com.example.airepo.ingestion.SourceFile;

import java.util.List;

public interface CodeChunker {
    List<CodeChunk> chunk(SourceFile file);
}
