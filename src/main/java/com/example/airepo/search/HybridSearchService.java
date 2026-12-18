package com.example.airepo.search;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class HybridSearchService {

    private final SemanticSearchService semantic;
    private final KeywordSearchService keyword;
    private final SearchProperties properties;

    HybridSearchService(SemanticSearchService semantic, KeywordSearchService keyword, SearchProperties properties) {
        this.semantic = semantic;
        this.keyword = keyword;
        this.properties = properties;
    }

    public List<SearchResult> search(SearchSnapshot snapshot, String query, int limit, SearchMode mode) {
        int candidates = Math.max(properties.candidates(), limit);
        return switch (mode) {
            case SEMANTIC -> semantic.search(snapshot, query, limit);
            case KEYWORD -> keyword.search(snapshot, query, limit);
            case HYBRID -> combine(semantic.search(snapshot, query, candidates), keyword.search(snapshot, query, candidates),
                    properties.rrfConstant(), limit);
        };
    }

    static List<SearchResult> combine(List<SearchResult> semantic, List<SearchResult> keyword, int constant, int limit) {
        Map<UUID, Ranked> ranking = new HashMap<>();
        add(ranking, semantic, constant);
        add(ranking, keyword, constant);
        return ranking.values().stream()
                .sorted(Comparator.comparingDouble(Ranked::score).reversed().thenComparing(item -> item.result().chunkId()))
                .limit(limit).map(item -> item.result().withFusion(item.score())).toList();
    }

    private static void add(Map<UUID, Ranked> ranking, List<SearchResult> results, int constant) {
        var seen = new HashSet<UUID>();
        for (int rank = 0; rank < results.size(); rank++) {
            SearchResult result = results.get(rank);
            if (!seen.add(result.chunkId())) {
                continue;
            }
            double score = 1.0 / (constant + rank + 1);
            ranking.merge(result.chunkId(), new Ranked(result, score), (left, right) -> new Ranked(
                    left.result().withKeywordScore(right.result().keywordScore()), left.score() + right.score()));
        }
    }

    private record Ranked(SearchResult result, double score) {}
}
