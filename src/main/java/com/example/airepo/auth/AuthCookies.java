package com.example.airepo.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import java.time.Duration;
import java.time.Instant;

@Component
class AuthCookies {

    static final String ACCESS = "ASKREPO_ACCESS";
    static final String REFRESH = "ASKREPO_REFRESH";
    private static final String REFRESH_PATH = "/api/v1/auth";
    private final AuthProperties properties;

    AuthCookies(AuthProperties properties) {
        this.properties = properties;
    }

    String read(HttpServletRequest request, String name) {
        var cookie = WebUtils.getCookie(request, name);
        return cookie == null ? null : cookie.getValue();
    }

    void write(HttpServletResponse response, AuthService.Session session) {
        cookie(response, ACCESS, session.access(), "/", remaining(session.accessExpires()));
        cookie(response, REFRESH, session.refresh(), REFRESH_PATH, remaining(session.refreshExpires()));
    }

    void clear(HttpServletResponse response) {
        cookie(response, ACCESS, "", "/", Duration.ZERO);
        cookie(response, REFRESH, "", REFRESH_PATH, Duration.ZERO);
    }

    private void cookie(HttpServletResponse response, String name, String value, String path, Duration lifetime) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value).path(path).maxAge(lifetime)
                .httpOnly(true).sameSite("Strict").secure(properties.secureCookies()).build().toString());
    }

    private static Duration remaining(Instant expires) {
        return Duration.ofSeconds(Math.max(0, Duration.between(Instant.now(), expires).toSeconds()));
    }
}
