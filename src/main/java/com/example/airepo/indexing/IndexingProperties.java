package com.example.airepo.indexing;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.worker")
public record IndexingProperties(@DefaultValue("3") int maxAttempts,
                                 @DefaultValue("2m") Duration lease) {
    public IndexingProperties {
        if (maxAttempts < 1 || maxAttempts > 10 || lease.toSeconds() < 60 || lease.toHours() > 1) {
            throw new IllegalArgumentException("Invalid indexing worker attempts or lease duration.");
        }
    }
}
