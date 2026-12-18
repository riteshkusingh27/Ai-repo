package com.example.airepo.ai;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Objects;

@Service
class SpringAiModels implements EmbeddingService, LlmService {

    private final EmbeddingModel embedding;
    private final ChatModel chat;
    private final ModelProperties properties;

    SpringAiModels(EmbeddingModel embedding, ChatModel chat, ModelProperties properties) {
        this.embedding = embedding;
        this.chat = chat;
        this.properties = properties;
    }

    @Override
    public List<float[]> embed(List<String> inputs) {
        List<float[]> vectors;
        try {
            vectors = embedding.embed(inputs);
        } catch (RuntimeException exception) {
            throw ModelAccessException.from(exception);
        }
        if (vectors == null || vectors.size() != inputs.size()) {
            throw new ModelAccessException("The AI provider returned an unexpected number of embedding vectors.", false, null);
        }
        for (float[] vector : vectors) {
            if (vector == null || vector.length != properties.dimensions()) {
                throw new ModelAccessException("The embedding model does not match the configured vector dimension.", false, null);
            }
            double norm = 0;
            for (float component : vector) {
                if (!Float.isFinite(component)) {
                    throw new ModelAccessException("The AI provider returned a non-finite embedding vector.", false, null);
                }
                norm += (double) component * component;
            }
            if (norm == 0) {
                throw new ModelAccessException("The AI provider returned a zero embedding vector.", false, null);
            }
        }
        return vectors;
    }

    @Override
    public String answer(String instructions, String questionAndContext) {
        String result;
        try {
            result = text(chat.call(prompt(instructions, questionAndContext)));
        } catch (RuntimeException exception) {
            throw ModelAccessException.from(exception);
        }
        if (result == null || result.isBlank()) {
            throw new ModelAccessException("The AI provider returned an empty answer.", true, null);
        }
        return result;
    }

    @Override
    public Flux<String> stream(String instructions, String questionAndContext) {
        return Flux.defer(() -> chat.stream(prompt(instructions, questionAndContext)))
                .mapNotNull(SpringAiModels::text)
                .filter(value -> !value.isEmpty())
                .onErrorMap(RuntimeException.class, ModelAccessException::from);
    }

    private static String text(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return null;
        }
        return response.getResult().getOutput().getText();
    }

    private static Prompt prompt(String instructions, String questionAndContext) {
        return new Prompt(List.of(new SystemMessage(Objects.requireNonNull(instructions)),
                new UserMessage(Objects.requireNonNull(questionAndContext))));
    }
}
