package com.example.airepo.chunking;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.chunking")
public record ChunkingProperties(@DefaultValue("3500") int maxCharacters,
                                 @DefaultValue("3") int overlapLines) {
    public ChunkingProperties {
        if (maxCharacters < 64 || maxCharacters > 100_000 || overlapLines < 0 || overlapLines > 100) {
            throw new IllegalArgumentException("Invalid chunk size or overlap.");
        }
    }
}
