package com.example.airepo.github;

import com.example.airepo.repository.GitHubRepositoryUrl;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GitHubTreeCacheTests {

    @Test
    void treatsUnavailableRedisAsACacheMiss() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("unavailable"));
        var cache = new GitHubTreeCache(redis, true, Duration.ofMinutes(5));

        assertThat(cache.find(new GitHubRepositoryUrl("owner", "repo"), "a".repeat(40))).isEmpty();
        cache.put(new GitHubRepositoryUrl("owner", "repo"), "a".repeat(40), "b".repeat(40));
    }

    @Test
    @SuppressWarnings("unchecked")
    void retrievesOnlyHashesFromTheNamespacedCommitKey() {
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("wrong");
        String commit = "a".repeat(40);
        String tree = "b".repeat(40);
        when(values.get("askrepo:github:tree:v1:owner/repo:" + commit)).thenReturn(tree);
        var cache = new GitHubTreeCache(redis, true, Duration.ofMinutes(5));

        assertThat(cache.find(new GitHubRepositoryUrl("owner", "repo"), commit)).contains(tree);
        assertThat(cache.find(new GitHubRepositoryUrl("other", "repo"), commit)).isEmpty();
    }
}
