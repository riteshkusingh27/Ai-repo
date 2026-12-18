package com.example.airepo.indexing;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/repositories/{id}")
class IndexingController {

    private final IndexingService service;

    IndexingController(IndexingService service) {
        this.service = service;
    }

    @PostMapping("/index")
    ResponseEntity<IndexingStatusResponse> index(@PathVariable UUID id) {
        return ResponseEntity.accepted().location(URI.create("/api/v1/repositories/" + id + "/status"))
                .body(service.enqueue(id));
    }

    @GetMapping("/status")
    IndexingStatusResponse status(@PathVariable UUID id) {
        return service.latest(id);
    }
}
