package com.example.airepo.search;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class HybridSearchServiceTests {

    @Test
    void fusesRanksAndUsesStableTieBreaking() {
        var first = hit(1, null);
        var shared = hit(2, null);
        var third = hit(3, 0.9);
        var keywordShared = hit(2, 0.7);

        var results = HybridSearchService.combine(List.of(first, shared), List.of(third, keywordShared), 60, 3);

        assertThat(results).extracting(SearchResult::chunkId)
                .containsExactly(shared.chunkId(), first.chunkId(), third.chunkId());
        assertThat(results.getFirst().keywordScore()).isEqualTo(0.7);
        assertThat(results.getFirst().fusionScore()).isGreaterThan(results.getLast().fusionScore());
    }

    private static SearchResult hit(long id, Double keyword) {
        return new SearchResult(new UUID(0, id), "Example.java", "code", 1, 2, null, null,
                null, null, keyword, null);
    }
}
