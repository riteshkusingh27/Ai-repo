package com.example.airepo.github;

import com.example.airepo.repository.GitHubRepositoryUrl;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitHubClientTests {

    private static final String COMMIT = "1".repeat(40);
    private static final String TREE = "2".repeat(40);
    private static final String BLOB = "3".repeat(40);
    private static final GitHubRepositoryUrl REPOSITORY = new GitHubRepositoryUrl("owner", "sample");
    private static final String PREFIX = "/repos/owner/sample";

    @Test
    void resolvesAnImmutableCommitAndFallsBackWhenTheRecursiveTreeIsTruncated() throws IOException {
        var replies = Map.of(
                PREFIX, """
                        {"private":false,"default_branch":"main"}
                        """,
                PREFIX + "/commits/main", """
                        {"sha":"%s"}
                        """.formatted(COMMIT),
                PREFIX + "/git/commits/" + COMMIT, """
                        {"tree":{"sha":"%s"}}
                        """.formatted(TREE),
                PREFIX + "/git/trees/" + TREE + "?recursive=1", """
                        {"truncated":true,"tree":[]}
                        """,
                PREFIX + "/git/trees/" + TREE, """
                        {"truncated":false,"tree":[{"type":"blob","mode":"100644","path":"README.md","sha":"%s","size":4}]}
                        """.formatted(BLOB),
                PREFIX + "/git/blobs/" + BLOB, """
                        {"sha":"%s","encoding":"base64","content":"Y29kZQ=="}
                        """.formatted(BLOB));

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String reply = replies.get(exchange.getRequestURI().toString());
            send(exchange, reply == null ? 404 : 200, reply == null ? "{}" : reply);
        });
        server.start();
        try {
            var client = client(server);
            var snapshot = client.resolve(REPOSITORY);
            assertThat(snapshot.commitSha()).isEqualTo(COMMIT);
            assertThat(client.files(REPOSITORY, snapshot)).singleElement().satisfies(file -> {
                assertThat(file.path()).isEqualTo("README.md");
                assertThat(new String(client.blob(REPOSITORY, file), StandardCharsets.UTF_8)).isEqualTo("code");
            });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void distinguishesRateLimitsFromPermanentAccessFailures() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            if (exchange.getRequestURI().toString().endsWith("/limited")) {
                exchange.getResponseHeaders().add("X-RateLimit-Remaining", "0");
            }
            send(exchange, 403, "{}");
        });
        server.start();
        try {
            var client = client(server);
            assertThatThrownBy(() -> client.resolve(new GitHubRepositoryUrl("owner", "limited")))
                    .isInstanceOfSatisfying(GitHubException.class, problem -> assertThat(problem.isRetryable()).isTrue());
            assertThatThrownBy(() -> client.resolve(REPOSITORY))
                    .isInstanceOfSatisfying(GitHubException.class, problem -> assertThat(problem.isRetryable()).isFalse());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void cachesOnlyTheImmutableTreeLookupOnRepeatResolution() throws IOException {
        var trees = new AtomicInteger();
        var calls = new AtomicInteger();
        var cached = new AtomicReference<String>();
        var cache = mock(GitHubTreeCache.class);
        when(cache.find(REPOSITORY, COMMIT)).thenAnswer(call -> Optional.ofNullable(cached.get()));
        doAnswer(call -> {
            cached.set(call.getArgument(2));
            return null;
        }).when(cache).put(REPOSITORY, COMMIT, TREE);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            switch (exchange.getRequestURI().getPath()) {
                case PREFIX -> send(exchange, 200, "{\"private\":false,\"default_branch\":\"main\"}");
                case PREFIX + "/commits/main" -> send(exchange, 200, "{\"sha\":\"" + COMMIT + "\"}");
                default -> {
                    trees.incrementAndGet();
                    send(exchange, 200, "{\"tree\":{\"sha\":\"" + TREE + "\"}}");
                }
            }
        });
        server.start();
        try {
            var properties = new GitHubProperties(URI.create("https://api.github.com"), "",
                    Duration.ofSeconds(4), Duration.ofSeconds(10), 20, 10, 10_000);
            var client = new GitHubClient(properties, JsonMapper.builder().build(),
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort()), cache);

            assertThat(client.resolve(REPOSITORY).treeSha()).isEqualTo(TREE);
            assertThat(calls).hasValue(3);
            assertThat(client.resolve(REPOSITORY).treeSha()).isEqualTo(TREE);
            assertThat(calls).hasValue(5);
            assertThat(trees).hasValue(1);
        } finally {
            server.stop(0);
        }
    }

    private static GitHubClient client(HttpServer server) {
        var properties = new GitHubProperties(URI.create("https://api.github.com"), "",
                Duration.ofSeconds(4), Duration.ofSeconds(10), 20, 10, 10_000);
        return new GitHubClient(properties, JsonMapper.builder().build(),
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                new GitHubTreeCache(null, false, Duration.ofMinutes(10)));
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (var stream = exchange.getResponseBody()) {
            stream.write(bytes);
        }
    }
}
