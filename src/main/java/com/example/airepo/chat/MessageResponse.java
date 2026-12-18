package com.example.airepo.chat;

import java.time.Instant;
import java.util.List;

public record MessageResponse(long sequence, String role, String content, Instant createdAt,
                              List<SourceCitation> sources) {}
