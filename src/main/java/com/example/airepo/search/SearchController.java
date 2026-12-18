package com.example.airepo.search;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repositories/{id}/search")
class SearchController {

    private final SearchSnapshotResolver snapshots;
    private final HybridSearchService search;
    private final SearchProperties properties;

    SearchController(SearchSnapshotResolver snapshots, HybridSearchService search, SearchProperties properties) {
        this.snapshots = snapshots;
        this.search = search;
        this.properties = properties;
    }

    @PostMapping
    List<SearchResult> search(@PathVariable UUID id, @Valid @RequestBody SearchRequest request) {
        int limit = request.limit() == null ? properties.defaultLimit() : request.limit();
        return search.search(snapshots.active(id), request.query(), limit,
                request.mode() == null ? SearchMode.HYBRID : request.mode());
    }
}
