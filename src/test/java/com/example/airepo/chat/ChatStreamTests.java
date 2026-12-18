package com.example.airepo.chat;

import com.example.airepo.ai.LlmService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(ChatStreamController.class)
@Import({ChatStreamService.class, ChatStreamExecutor.class})
class ChatStreamTests {

    @Autowired private MockMvc mvc;
    @MockitoBean private ChatService chat;
    @MockitoBean private LlmService model;

    @Test
    void streamsFragmentsAndPersistsOnlyTheCompletedGroundedAnswer() throws Exception {
        UUID repository = UUID.randomUUID();
        var citation = new SourceCitation("S1", "Example.java", 1, 4, "1".repeat(40), "https://github.com");
        when(chat.prepare(eq(repository), any(ChatRequest.class)))
                .thenReturn(new ChatService.Prepared(new ContextBuilder.Context("[]", List.of(citation)), "prompt"));
        when(model.stream(PromptBuilder.INSTRUCTIONS, "prompt")).thenReturn(Flux.just("It validates ", "orders. [S1]"));

        var result = mvc.perform(post("/api/v1/repositories/{id}/chat/stream", repository)
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.TEXT_EVENT_STREAM)
                        .content("""
                                {"question":"What happens?"}
                                """))
                .andExpect(request().asyncStarted()).andReturn();

        mvc.perform(asyncDispatch(result)).andExpect(status().isOk())
                .andExpect(content().string(containsString("event:metadata")))
                .andExpect(content().string(containsString("event:content")))
                .andExpect(content().string(containsString("event:citations")))
                .andExpect(content().string(containsString("event:completion")));
        verify(chat).save(eq(repository), any(ChatRequest.class),
                eq(new ChatResponse("It validates orders. [S1]", List.of(citation))));
    }
}
