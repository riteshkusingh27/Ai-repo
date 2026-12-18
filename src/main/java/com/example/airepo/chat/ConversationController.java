package com.example.airepo.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repositories/{repository}/conversations")
class ConversationController {

    private final ConversationService conversations;

    ConversationController(ConversationService conversations) {
        this.conversations = conversations;
    }

    @GetMapping
    List<ConversationResponse> list(@PathVariable UUID repository) {
        return conversations.list(repository);
    }

    @PostMapping
    ResponseEntity<ConversationResponse> create(@PathVariable UUID repository, @Valid @RequestBody Create request) {
        var created = conversations.create(repository, request.title());
        return ResponseEntity.created(URI.create("/api/v1/repositories/" + repository + "/conversations/" + created.id()))
                .body(created);
    }

    @GetMapping("/{id}/messages")
    MessagePage messages(@PathVariable UUID repository, @PathVariable UUID id,
                         @RequestParam(defaultValue = "9223372036854775807") @Min(1) long before,
                         @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
        return conversations.messages(repository, id, before, limit);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID repository, @PathVariable UUID id) {
        conversations.delete(repository, id);
        return ResponseEntity.noContent().build();
    }

    record Create(@Size(max = 120) String title) {}
}
