package com.example.airepo.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;

public class ModelAccessException extends ResponseStatusException {

    private final boolean retryable;

    ModelAccessException(String detail, boolean retryable, Throwable cause) {
        super(retryable ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY, detail, cause);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }

    static ModelAccessException from(RuntimeException cause) {
        for (Throwable error = cause; error != null; error = error.getCause()) {
            int status = switch (error) {
                case RestClientResponseException response -> response.getStatusCode().value();
                case WebClientResponseException response -> response.getStatusCode().value();
                default -> 0;
            };
            if (status == 429) {
                return new ModelAccessException("The configured AI provider is rate limited.", true, cause);
            }
            if (status >= 400 && status < 500) {
                return new ModelAccessException("The configured AI provider rejected the request.", false, cause);
            }
        }
        return new ModelAccessException("The configured AI provider is unavailable.", true, cause);
    }
}
