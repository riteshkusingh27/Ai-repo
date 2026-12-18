package com.example.airepo.ingestion;

import java.util.UUID;

public record SourceFile(UUID id, String path, String language, String content) {}
