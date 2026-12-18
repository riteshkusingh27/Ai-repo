package com.example.airepo.github;

import com.example.airepo.repository.GitHubRepositoryUrl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
class GitHubTreeCache {

    private static final Logger LOG = LoggerFactory.getLogger(GitHubTreeCache.class);
    private final StringRedisTemplate redis;
    private final boolean enabled;
    private final Duration ttl;

    GitHubTreeCache(StringRedisTemplate redis, @Value("${askrepo.cache.enabled:false}") boolean enabled,
                    @Value("${askrepo.cache.ttl:30m}") Duration ttl) {
        if (ttl.isZero() || ttl.isNegative() || ttl.compareTo(Duration.ofDays(7)) > 0) {
            throw new IllegalArgumentException("GitHub tree cache TTL must be positive and at most seven days.");
        }
        this.redis = redis;
        this.enabled = enabled;
        this.ttl = ttl;
    }

    Optional<String> find(GitHubRepositoryUrl repository, String commit) {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(redis.opsForValue().get(key(repository, commit)))
                    .filter(value -> value.matches("[0-9a-f]{40}"));
        } catch (DataAccessException exception) {
            LOG.debug("Redis tree lookup failed. Continuing with GitHub.");
            return Optional.empty();
        }
    }

    void put(GitHubRepositoryUrl repository, String commit, String tree) {
        if (!enabled) {
            return;
        }
        try {
            redis.opsForValue().set(key(repository, commit), tree, ttl);
        } catch (DataAccessException exception) {
            LOG.debug("Redis tree write failed. Continuing without the cache.");
        }
    }

    private static String key(GitHubRepositoryUrl repository, String commit) {
        return "askrepo:github:tree:v1:" + repository.owner() + "/" + repository.name() + ":" + commit;
    }
}
