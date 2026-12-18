package com.example.airepo.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.ai")
public record ModelProperties(@DefaultValue("ollama") String provider,
                              @DefaultValue("nomic-embed-text:v1.5") String embeddingModel,
                              @DefaultValue("v1.5") String embeddingRevision,
                              @DefaultValue("768") int dimensions,
                              @DefaultValue("16") int batchSize) {

    public ModelProperties {
        if (!provider.matches("[a-z0-9-]{1,30}") || embeddingModel.isBlank() || embeddingModel.length() > 100
                || embeddingRevision.isBlank() || embeddingRevision.length() > 40
                || dimensions < 1 || dimensions > 2000 || batchSize < 1 || batchSize > 64) {
            throw new IllegalArgumentException("Invalid embedding model configuration.");
        }
    }

    public String modelKey() {
        return provider + "/" + embeddingModel + "/" + embeddingRevision + "/" + dimensions;
    }
}
