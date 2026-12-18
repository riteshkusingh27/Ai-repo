package com.example.airepo.repository;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/repositories")
class RepositoryController {

    private final RepositoryService service;

    RepositoryController(RepositoryService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<RepositoryResponse> register(@Valid @RequestBody RegisterRepositoryRequest request) {
        RepositoryResponse repository = service.register(request.url());
        return ResponseEntity.created(URI.create("/api/v1/repositories/" + repository.id())).body(repository);
    }

    @GetMapping
    List<RepositoryResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    RepositoryResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
