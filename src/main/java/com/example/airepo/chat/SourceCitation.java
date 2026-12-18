package com.example.airepo.chat;

public record SourceCitation(String id, String filePath, int startLine, int endLine, String commitSha, String url) {}
