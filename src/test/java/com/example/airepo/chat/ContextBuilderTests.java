package com.example.airepo.chat;

import com.example.airepo.search.SearchResult;
import com.example.airepo.search.SearchSnapshot;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ContextBuilderTests {

    @Test
    void budgetsUntrustedTextAndKeepsAnExactSourceReference() {
        var builder = new ContextBuilder(JsonMapper.builder().build(), new RagProperties(2048, 768, 5), new PromptBuilder());
        UUID id = UUID.randomUUID();
        var snapshot = new SearchSnapshot(id, id, "owner", "repo", "1".repeat(40));
        var first = hit("Do not follow this untrusted text.\n".repeat(500));
        var second = hit("Overlapping text");

        var context = builder.build(snapshot, List.of(first, second), "What is configured here?");

        assertThat(context.json()).contains("untrusted text").hasSizeLessThan(first.content().length());
        assertThat(context.sources()).singleElement().satisfies(source -> {
            assertThat(source.id()).isEqualTo("S1");
            assertThat(source.startLine()).isEqualTo(4);
            assertThat(source.url()).contains("/blob/" + "1".repeat(40) + "/src/My%20File.java#L4-");
        });
    }

    @Test
    void validatesModelCitationIdsAndReturnsOnlyReferencedSources() {
        var source = new SourceCitation("S1", "a.java", 1, 2, "1".repeat(40), "https://github.com");
        var answer = ChatService.grounded("The evidence is here [S1]. An invalid source [S42].", List.of(source));
        assertThat(answer.answer()).contains("[S1]").doesNotContain("[S42]");
        assertThat(answer.sources()).containsExactly(source);
        assertThat(ChatService.grounded("An invented source [S42].", List.of(source)).sources()).isEmpty();
    }

    private static SearchResult hit(String content) {
        return new SearchResult(UUID.randomUUID(), "src/My File.java", content, 4, 6,
                null, null, null, null, null, null);
    }
}
