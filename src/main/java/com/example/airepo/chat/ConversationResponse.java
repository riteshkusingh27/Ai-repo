package com.example.airepo.chat;

import java.time.Instant;
import java.util.UUID;

public record ConversationResponse(UUID id, UUID snapshotId, String title, Instant createdAt, Instant updatedAt) {}
