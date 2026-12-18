package com.example.airepo.ai;

import reactor.core.publisher.Flux;

public interface LlmService {
    String answer(String instructions, String questionAndContext);
    Flux<String> stream(String instructions, String questionAndContext);
}
