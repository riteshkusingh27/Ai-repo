package com.example.airepo.github;

public class GitHubException extends RuntimeException {

    private final boolean retryable;

    GitHubException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
