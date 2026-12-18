package com.example.airepo.auth;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.auth")
public record AuthProperties(@DefaultValue("false") boolean secureCookies,
                             @DefaultValue("15m") Duration accessTtl,
                             @DefaultValue("14d") Duration refreshTtl) {

    public AuthProperties {
        if (accessTtl.compareTo(Duration.ofMinutes(1)) < 0 || accessTtl.compareTo(Duration.ofHours(1)) > 0
                || refreshTtl.compareTo(accessTtl) <= 0 || refreshTtl.compareTo(Duration.ofDays(30)) > 0) {
            throw new IllegalArgumentException("Invalid authentication token lifetimes.");
        }
    }
}
