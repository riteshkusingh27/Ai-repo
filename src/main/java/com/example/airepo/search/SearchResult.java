package com.example.airepo.search;

import java.util.UUID;

public record SearchResult(UUID chunkId, String filePath, String content, int startLine, int endLine,
                           String className, String symbolName, Double distance, Double similarity,
                           Double keywordScore, Double fusionScore) {

    SearchResult withFusion(double score) {
        return new SearchResult(chunkId, filePath, content, startLine, endLine, className, symbolName,
                distance, similarity, keywordScore, score);
    }

    SearchResult withKeywordScore(Double score) {
        return new SearchResult(chunkId, filePath, content, startLine, endLine, className, symbolName,
                distance, similarity, score, fusionScore);
    }
}
