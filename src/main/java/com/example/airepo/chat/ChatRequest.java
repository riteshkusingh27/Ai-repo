package com.example.airepo.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ChatRequest(@NotBlank @Size(max = 1000) String question, UUID conversationId) {}
