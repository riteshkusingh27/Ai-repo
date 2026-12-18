package com.example.airepo.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpringAiModelsTests {

    private final EmbeddingModel embeddings = mock(EmbeddingModel.class);
    private final ChatModel chat = mock(ChatModel.class);
    private final SpringAiModels models = new SpringAiModels(embeddings, chat,
            new ModelProperties("ollama", "local-test", "v1", 2, 4));

    @Test
    void acceptsOneEmbeddingPerInputAndChecksTheConfiguredDimension() {
        when(embeddings.embed(List.of("code"))).thenReturn(List.of(new float[]{1, 2}));
        when(embeddings.embed(List.of("bad"))).thenReturn(List.of(new float[]{1}));

        assertThat(models.embed("code")).containsExactly(1, 2);
        assertThatThrownBy(() -> models.embed("bad")).isInstanceOf(ModelAccessException.class)
                .hasMessageContaining("vector dimension");
    }

    @Test
    void returnsTheModelsAnswer() {
        when(chat.call(any(Prompt.class))).thenReturn(new ChatResponse(
                List.of(new Generation(new AssistantMessage("Uses a repository.")))));

        assertThat(models.answer("Use the code.", "How does it persist?")).isEqualTo("Uses a repository.");
    }
}
