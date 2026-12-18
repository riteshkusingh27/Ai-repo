package com.example.airepo.ingestion;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.ingestion")
public record IngestionProperties(@DefaultValue("262144") int maxFileBytes) {

    public IngestionProperties {
        if (maxFileBytes < 1 || maxFileBytes > 1_000_000) {
            throw new IllegalArgumentException("Maximum source file size must be between 1 and 1000000 bytes.");
        }
    }
}
