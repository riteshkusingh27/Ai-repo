package com.example.airepo.auth;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "askrepo.worker.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "ASKREPO_RUN_DB_TESTS", matches = "true")
@Transactional
class AuthSecurityTests {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;

    @Test
    void requiresCsrfAndRejectsAnotherAccountsRepository() throws Exception {
        mvc.perform(get("/api/v1/repositories")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isForbidden());
        Session primary = register();
        Session other = register();
        var created = mvc.perform(post("/api/v1/repositories").cookie(primary.access(), primary.csrf().cookie())
                        .header("X-XSRF-TOKEN", primary.csrf().token()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"url":"https://github.com/askrepo-integration/account-isolation"}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String path = Objects.requireNonNull(created.getHeader("Location"));
        assertThat(created.getCookie("XSRF-TOKEN")).isNull();
        mvc.perform(post(path + "/index").cookie(primary.access(), primary.csrf().cookie())
                        .header("X-XSRF-TOKEN", primary.csrf().token()))
                .andExpect(status().isAccepted());
        mvc.perform(get(path).cookie(primary.access())).andExpect(status().isOk());
        mvc.perform(get(path).cookie(other.access())).andExpect(status().isNotFound());
        assertThat(mvc.perform(get("/api/v1/repositories").cookie(other.access())).andReturn().getResponse()
                .getContentAsString()).isEqualTo("[]");
    }

    @Test
    void rotatesRefreshTokensAndRevokesTheSessionOnLogout() throws Exception {
        Session original = register();
        var rotated = mvc.perform(post("/api/v1/auth/refresh").cookie(original.refresh(), original.csrf().cookie())
                        .header("X-XSRF-TOKEN", original.csrf().token()))
                .andExpect(status().isOk()).andReturn().getResponse();
        Cookie newAccess = cookie(rotated, AuthCookies.ACCESS);
        Cookie newRefresh = cookie(rotated, AuthCookies.REFRESH);
        assertThat(newRefresh.getValue()).isNotEqualTo(original.refresh().getValue());
        mvc.perform(get("/api/v1/auth/me").cookie(original.access())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(original.refresh(), original.csrf().cookie())
                        .header("X-XSRF-TOKEN", original.csrf().token())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/logout").cookie(newAccess, newRefresh, original.csrf().cookie())
                        .header("X-XSRF-TOKEN", original.csrf().token())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").cookie(newAccess)).andExpect(status().isUnauthorized());
    }

    private Session register() throws Exception {
        var before = csrf();
        var response = mvc.perform(post("/api/v1/auth/register").cookie(before.cookie())
                        .header("X-XSRF-TOKEN", before.token()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s@example.test","password":"local-test-passphrase"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return new Session(cookie(response, AuthCookies.ACCESS), cookie(response, AuthCookies.REFRESH), csrf());
    }

    private Csrf csrf() throws Exception {
        var response = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        return new Csrf(cookie(response, "XSRF-TOKEN"),
                mapper.readTree(response.getContentAsString()).path("token").asText());
    }

    private static Cookie cookie(MockHttpServletResponse response, String name) {
        return Objects.requireNonNull(response.getCookie(name), name + " cookie");
    }

    private record Csrf(Cookie cookie, String token) {}
    private record Session(Cookie access, Cookie refresh, Csrf csrf) {}
}
