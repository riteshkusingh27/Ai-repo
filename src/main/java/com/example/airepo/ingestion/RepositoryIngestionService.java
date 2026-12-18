package com.example.airepo.ingestion;

import com.example.airepo.github.GitHubClient;
import com.example.airepo.github.GitHubProperties;
import com.example.airepo.repository.GitHubRepositoryUrl;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class RepositoryIngestionService {

    private final GitHubClient github;
    private final GitHubProperties limits;
    private final SourceFileFilter filter;
    private final SourceFileService files;

    RepositoryIngestionService(GitHubClient github, GitHubProperties limits, SourceFileFilter filter,
                               SourceFileService files) {
        this.github = github;
        this.limits = limits;
        this.filter = filter;
        this.files = files;
    }

    public Result ingest(UUID snapshotId, GitHubRepositoryUrl repository, GitHubClient.Snapshot snapshot,
                         Runnable assertClaim) {
        var saved = new ArrayList<SourceFile>();
        int skipped = 0;
        int downloaded = 0;
        long downloadedBytes = 0;
        for (var file : github.files(repository, snapshot)) {
            assertClaim.run();
            var language = filter.language(file);
            if (language.isEmpty()) {
                skipped++;
                continue;
            }
            if (++downloaded > limits.maxFiles() || (downloadedBytes += file.bytes()) > limits.maxRepositoryBytes()) {
                throw new IllegalArgumentException("Repository exceeds the configured source ingestion limits.");
            }
            byte[] bytes = github.blob(repository, file);
            var content = filter.permittedContent(bytes);
            if (content.isEmpty()) {
                skipped++;
                continue;
            }
            assertClaim.run();
            saved.add(files.save(snapshotId, file.path(), language.get(), content.get(), bytes));
        }
        return new Result(List.copyOf(saved), skipped);
    }

    public record Result(List<SourceFile> files, int skipped) {}
}
