package com.example.airepo.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.rag")
public record RagProperties(@DefaultValue("8192") int contextTokens,
                            @DefaultValue("768") int answerTokens,
                            @DefaultValue("8") int topK) {

    public RagProperties {
        if (contextTokens < 2048 || contextTokens > 128_000 || answerTokens < 64 || answerTokens > contextTokens / 2
                || topK < 1 || topK > 30) {
            throw new IllegalArgumentException("Invalid RAG token or retrieval limits.");
        }
    }
}
