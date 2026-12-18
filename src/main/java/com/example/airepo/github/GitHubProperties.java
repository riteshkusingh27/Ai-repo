package com.example.airepo.github;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.github")
public record GitHubProperties(
        @DefaultValue("https://api.github.com") URI baseUrl,
        @DefaultValue("") String token,
        @DefaultValue("4s") Duration connectTimeout,
        @DefaultValue("20s") Duration readTimeout,
        @DefaultValue("10000") int maxTreeEntries,
        @DefaultValue("2500") int maxFiles,
        @DefaultValue("20000000") long maxRepositoryBytes) {

    public GitHubProperties {
        if (!"https".equalsIgnoreCase(baseUrl.getScheme()) || !"api.github.com".equalsIgnoreCase(baseUrl.getHost())
                || baseUrl.getRawUserInfo() != null || baseUrl.getPort() != -1 || baseUrl.getRawQuery() != null
                || baseUrl.getRawFragment() != null
                || !baseUrl.getRawPath().isEmpty() && !"/".equals(baseUrl.getRawPath())) {
            throw new IllegalArgumentException("The GitHub API origin must be https://api.github.com.");
        }
        if (connectTimeout.isNegative() || connectTimeout.isZero() || readTimeout.isNegative() || readTimeout.isZero()
                || maxTreeEntries < 1 || maxTreeEntries > 100000 || maxFiles < 1 || maxRepositoryBytes < 1) {
            throw new IllegalArgumentException("GitHub timeouts and repository limits must be positive and bounded.");
        }
    }

    @Override
    public String toString() {
        return "GitHubProperties[baseUrl=" + baseUrl + ", maxFiles=" + maxFiles + "]";
    }
}
