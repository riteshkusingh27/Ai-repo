package com.example.airepo.chat;

import com.example.airepo.ai.LlmService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
class ChatStreamService {

    private static final long STREAM_TIMEOUT_MILLIS = 120_000;
    private static final int MAX_ANSWER_CHARACTERS = 100_000;
    private final ThreadPoolTaskExecutor workers;
    private final ChatService chats;
    private final LlmService models;

    ChatStreamService(@Qualifier("chatStreamPool") ThreadPoolTaskExecutor workers, ChatService chats, LlmService models) {
        this.workers = workers;
        this.chats = chats;
        this.models = models;
    }

    SseEmitter open(UUID repository, ChatRequest request) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        var closed = new AtomicBoolean();
        var task = new FutureTask<Void>(() -> {
            run(repository, request, emitter, closed);
            return null;
        });
        emitter.onTimeout(() -> {
            if (closed.compareAndSet(false, true)) {
                task.cancel(true);
                emitter.complete();
            }
        });
        emitter.onError(error -> cancel(closed, task));
        emitter.onCompletion(() -> cancel(closed, task));
        try {
            workers.execute(task);
        } catch (RejectedExecutionException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "All answer streams are currently busy.");
        }
        return emitter;
    }

    private void run(UUID repository, ChatRequest request, SseEmitter emitter, AtomicBoolean closed) {
        try {
            var prepared = chats.prepare(repository, request);
            if (closed.get()) {
                return;
            }
            send(emitter, "metadata", new Metadata(UUID.randomUUID(), request.conversationId()));
            ChatResponse response;
            if (prepared.context().sources().isEmpty()) {
                response = new ChatResponse(ChatService.INSUFFICIENT, List.of());
            } else {
                var text = new StringBuilder();
                try (var fragments = models.stream(PromptBuilder.INSTRUCTIONS, prepared.prompt())
                        .timeout(Duration.ofSeconds(60)).toStream(1)) {
                    var iterator = fragments.iterator();
                    while (!closed.get() && iterator.hasNext()) {
                        String fragment = iterator.next();
                        if (text.length() + fragment.length() > MAX_ANSWER_CHARACTERS) {
                            throw new IllegalStateException("Answer exceeded the stream limit.");
                        }
                        text.append(fragment);
                        send(emitter, "content", new Fragment(fragment));
                    }
                }
                response = ChatService.grounded(text.toString(), prepared.context().sources());
            }
            if (!closed.get()) {
                send(emitter, "citations", response.sources());
                chats.save(repository, request, response);
                send(emitter, "completion", response);
            }
        } catch (IOException exception) {
            // A disconnected servlet client cannot receive additional events.
        } catch (RuntimeException exception) {
            if (!closed.get()) {
                try {
                    String message = exception instanceof ResponseStatusException status && status.getReason() != null
                            ? status.getReason() : "The answer stream ended before completion.";
                    send(emitter, "error", new StreamError(message));
                } catch (IOException ignored) {
                    // The connection may have closed while writing the error event.
                }
            }
        } finally {
            if (closed.compareAndSet(false, true)) {
                emitter.complete();
            }
        }
    }

    private static void cancel(AtomicBoolean closed, FutureTask<Void> task) {
        if (closed.compareAndSet(false, true)) {
            task.cancel(true);
        }
    }

    private static void send(SseEmitter emitter, String name, Object value) throws IOException {
        emitter.send(SseEmitter.event().name(name).data(value, org.springframework.http.MediaType.APPLICATION_JSON));
    }

    private record Metadata(UUID requestId, UUID conversationId) {}
    private record Fragment(String text) {}
    private record StreamError(String message) {}
}
