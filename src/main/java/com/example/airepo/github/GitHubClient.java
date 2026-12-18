package com.example.airepo.github;

import com.example.airepo.repository.GitHubRepositoryUrl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

@Component
public class GitHubClient {

    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}");
    private static final int MAX_JSON_BYTES = 24_000_000;

    private final GitHubProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient client;
    private final URI origin;
    private final GitHubTreeCache cache;

    @Autowired
    public GitHubClient(GitHubProperties properties, ObjectMapper mapper, GitHubTreeCache cache) {
        this(properties, mapper, properties.baseUrl(), cache);
    }

    GitHubClient(GitHubProperties properties, ObjectMapper mapper, URI origin, GitHubTreeCache cache) {
        this.properties = properties;
        this.mapper = mapper;
        this.origin = origin;
        this.cache = cache;
        client = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public Snapshot resolve(GitHubRepositoryUrl repository) {
        String repo = repositoryPath(repository);
        JsonNode metadata = get(repo);
        if (!metadata.has("private") || metadata.path("private").asBoolean()) {
            throw new GitHubException("Only public GitHub repositories are supported.", false);
        }
        String branch = requiredText(metadata, "default_branch");
        String commit = hash(requiredText(get(repo + "/commits/" + encode(branch)), "sha"));
        String tree = cache.find(repository, commit).orElseGet(() -> {
            String resolved = hash(requiredText(get(repo + "/git/commits/" + commit).path("tree"), "sha"));
            cache.put(repository, commit, resolved);
            return resolved;
        });
        return new Snapshot(branch, commit, tree);
    }

    public List<TreeFile> files(GitHubRepositoryUrl repository, Snapshot snapshot) {
        String path = repositoryPath(repository) + "/git/trees/";
        var files = new ArrayList<TreeFile>();
        JsonNode recursive = get(path + hash(snapshot.treeSha()) + "?recursive=1");
        if (!recursive.path("truncated").asBoolean()) {
            collect(recursive, "", files, null, 0);
            return List.copyOf(files);
        }

        ArrayDeque<TreeDirectory> pending = new ArrayDeque<>();
        pending.add(new TreeDirectory("", snapshot.treeSha()));
        int visited = 0;
        while (!pending.isEmpty()) {
            TreeDirectory directory = pending.removeFirst();
            JsonNode tree = get(path + hash(directory.sha()));
            if (tree.path("truncated").asBoolean()) {
                throw new GitHubException("A GitHub directory exceeds the tree response limit.", false);
            }
            visited = collect(tree, directory.path(), files, pending, visited);
        }
        return List.copyOf(files);
    }

    public byte[] blob(GitHubRepositoryUrl repository, TreeFile file) {
        JsonNode blob = get(repositoryPath(repository) + "/git/blobs/" + hash(file.sha()));
        if (!"base64".equals(blob.path("encoding").asText())) {
            throw new GitHubException("Unsupported GitHub blob encoding.", false);
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(requiredText(blob, "content").replaceAll("\\s", ""));
            if (bytes.length != file.bytes() || !file.sha().equals(blob.path("sha").asText())) {
                throw new GitHubException("GitHub blob metadata differs from the indexed tree.", false);
            }
            return bytes;
        } catch (IllegalArgumentException exception) {
            throw new GitHubException("GitHub returned an invalid blob.", false);
        }
    }

    private int collect(JsonNode response, String prefix, List<TreeFile> files,
                        ArrayDeque<TreeDirectory> pending, int visited) {
        JsonNode tree = response.path("tree");
        if (!tree.isArray() || (long) visited + tree.size() > properties.maxTreeEntries()) {
            throw new GitHubException("GitHub repository exceeds the configured tree entry limit.", false);
        }
        for (JsonNode entry : tree) {
            String kind = requiredText(entry, "type");
            String itemPath = prefix + requiredText(entry, "path");
            if ("tree".equals(kind) && pending != null) {
                pending.addLast(new TreeDirectory(itemPath + "/", hash(requiredText(entry, "sha"))));
            } else if ("blob".equals(kind) && !"120000".equals(entry.path("mode").asText())) {
                long size = entry.path("size").asLong(-1);
                if (size < 0) {
                    throw new GitHubException("GitHub returned a file without a valid size.", false);
                }
                files.add(new TreeFile(itemPath, hash(requiredText(entry, "sha")), size));
            }
        }
        return visited + tree.size();
    }

    private JsonNode get(String path) {
        HttpRequest.Builder request = HttpRequest.newBuilder(origin.resolve(path))
                .timeout(properties.readTimeout())
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AskRepo")
                .GET();
        if (properties.token() != null && !properties.token().isBlank()) {
            request.header("Authorization", "Bearer " + properties.token());
        }
        var pending = client.sendAsync(request.build(), info -> new BoundedBodySubscriber());
        try {
            HttpResponse<byte[]> response = pending.get(properties.readTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) {
                throw responseError(response);
            }
            return mapper.readTree(response.body());
        } catch (InterruptedException exception) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new GitHubException("GitHub request was interrupted.", true);
        } catch (TimeoutException exception) {
            pending.cancel(true);
            throw new GitHubException("GitHub API request timed out.", true);
        } catch (ExecutionException exception) {
            throw new GitHubException("GitHub API connection failed or response exceeded the byte limit.", true);
        } catch (tools.jackson.core.JacksonException exception) {
            throw new GitHubException("GitHub API returned malformed JSON.", false);
        }
    }

    private static GitHubException responseError(HttpResponse<?> response) {
        int status = response.statusCode();
        boolean limited = status == 429 || status == 403 && (response.headers().firstValue("Retry-After").isPresent()
                || response.headers().firstValue("X-RateLimit-Remaining").filter("0"::equals).isPresent());
        if (limited) {
            return new GitHubException("GitHub API rate limit reached.", true);
        }
        return switch (status) {
            case 404 -> new GitHubException("GitHub repository or commit was not found.", false);
            case 401, 403 -> new GitHubException("GitHub rejected the request credentials or access.", false);
            default -> new GitHubException("GitHub API returned HTTP " + status + ".", status >= 500);
        };
    }

    private static String repositoryPath(GitHubRepositoryUrl repository) {
        return "/repos/" + encode(repository.owner()) + "/" + encode(repository.name());
    }

    private static String encode(String input) {
        return URLEncoder.encode(input, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String requiredText(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isString() || value.asText().isBlank()) {
            throw new GitHubException("GitHub response is missing " + field + ".", false);
        }
        return value.asText();
    }

    private static String hash(String value) {
        if (!SHA.matcher(value).matches()) {
            throw new GitHubException("GitHub returned an invalid Git object identifier.", false);
        }
        return value;
    }

    private static class BoundedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private long bytes;

        @Override
        public CompletionStage<byte[]> getBody() {
            return delegate.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            delegate.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            bytes += buffers.stream().mapToLong(ByteBuffer::remaining).sum();
            if (bytes > MAX_JSON_BYTES) {
                subscription.cancel();
                delegate.onError(new IOException("GitHub response exceeded the byte limit."));
                return;
            }
            delegate.onNext(buffers);
        }

        @Override
        public void onError(Throwable error) {
            delegate.onError(error);
        }

        @Override
        public void onComplete() {
            delegate.onComplete();
        }
    }

    public record Snapshot(String branch, String commitSha, String treeSha) {}
    public record TreeFile(String path, String sha, long bytes) {}
    private record TreeDirectory(String path, String sha) {}
}
