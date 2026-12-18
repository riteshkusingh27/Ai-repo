package com.example.airepo.chunking;

import com.example.airepo.ingestion.ContentHash;

public record CodeChunk(String content, int startLine, int endLine, String className, String symbolName) {
    public String contentHash() {
        return ContentHash.sha256(content);
    }
}
