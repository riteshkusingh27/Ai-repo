package com.example.airepo.repository;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(RepositoryController.class)
class RepositoryControllerTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RepositoryService service;

    @Test
    void createsRepositoryWithLocation() throws Exception {
        UUID id = UUID.randomUUID();
        String url = "https://github.com/owner/sample";
        when(service.register(url)).thenReturn(new RepositoryResponse(
                id, "owner", "sample", url, RepositoryStatus.PENDING, Instant.now()));

        mvc.perform(post("/api/v1/repositories").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"url":"https://github.com/owner/sample"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/repositories/" + id))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void rejectsMissingUrl() throws Exception {
        mvc.perform(post("/api/v1/repositories").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("url must not be blank"));
        verifyNoInteractions(service);
    }
}
