package com.example.airepo.testsupport;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

public final class TestAccount {

    private TestAccount() {}

    public static void signIn() {
        authenticate(UUID.randomUUID());
    }

    public static void signIn(JdbcClient jdbc) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO accounts (id, email, password_hash) VALUES (:id, :email, 'test-only')")
                .param("id", id).param("email", id + "@example.test").update();
        authenticate(id);
    }

    public static void clear() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticate(UUID id) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(id, null, List.of()));
        SecurityContextHolder.setContext(context);
    }
}
