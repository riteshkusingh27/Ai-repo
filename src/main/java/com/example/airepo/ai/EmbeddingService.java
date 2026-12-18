package com.example.airepo.ai;

import java.util.List;

public interface EmbeddingService {
    List<float[]> embed(List<String> inputs);

    default float[] embed(String input) {
        return embed(List.of(input)).getFirst();
    }
}
