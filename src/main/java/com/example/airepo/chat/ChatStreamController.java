package com.example.airepo.chat;

import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@RestController
class ChatStreamController {

    private final ChatStreamService streams;

    ChatStreamController(ChatStreamService streams) {
        this.streams = streams;
    }

    @PostMapping(path = "/api/v1/repositories/{id}/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@PathVariable UUID id, @Valid @RequestBody ChatRequest request) {
        return streams.open(id, request);
    }
}
