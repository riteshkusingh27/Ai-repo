package com.example.airepo.auth;

import com.example.airepo.ingestion.ContentHash;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final AuthProperties properties;
    private final String timingHash;

    AuthService(JdbcClient jdbc, PasswordEncoder passwords, AuthProperties properties) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.properties = properties;
        timingHash = passwords.encode(token());
    }

    @Transactional
    public Session register(String email, String password) {
        validatePassword(password);
        var account = new Account(UUID.randomUUID(), normalizedEmail(email));
        try {
            jdbc.sql("INSERT INTO accounts (id, email, password_hash) VALUES (:id, :email, :password)")
                    .param("id", account.id()).param("email", account.email())
                    .param("password", passwords.encode(password)).update();
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account already exists for this email.");
        }
        return issue(account, Instant.now().plus(properties.refreshTtl()));
    }

    @Transactional
    public Session login(String email, String password) {
        validatePassword(password);
        var credentials = jdbc.sql("SELECT id, email, password_hash FROM accounts WHERE email = :email")
                .param("email", normalizedEmail(email))
                .query((row, number) -> new Credentials(new Account(row.getObject("id", UUID.class),
                        row.getString("email")), row.getString("password_hash"))).optional();
        boolean valid = passwords.matches(password, credentials.map(Credentials::hash).orElse(timingHash));
        if (credentials.isEmpty() || !valid) {
            throw invalidSession("Email or password is incorrect.");
        }
        return issue(credentials.get().account(), Instant.now().plus(properties.refreshTtl()));
    }

    @Transactional
    public Session refresh(String current) {
        if (!validToken(current)) {
            throw invalidSession("Your session has expired.");
        }
        String access = token();
        String refresh = token();
        Instant accessExpires = Instant.now().plus(properties.accessTtl());
        return jdbc.sql("""
                UPDATE auth_sessions s SET access_hash = :access, refresh_hash = :refresh,
                    access_expires_at = LEAST(:accessExpires, s.refresh_expires_at)
                FROM accounts a
                WHERE s.account_id = a.id AND s.refresh_hash = :old AND s.refresh_expires_at > CURRENT_TIMESTAMP
                RETURNING a.id, a.email, s.access_expires_at, s.refresh_expires_at
                """).param("access", ContentHash.sha256(access)).param("refresh", ContentHash.sha256(refresh))
                .param("accessExpires", atUtc(accessExpires)).param("old", ContentHash.sha256(current))
                .query((row, number) -> new Session(new Account(row.getObject("id", UUID.class), row.getString("email")),
                        access, refresh, row.getObject("access_expires_at", OffsetDateTime.class).toInstant(),
                        row.getObject("refresh_expires_at", OffsetDateTime.class).toInstant()))
                .optional().orElseThrow(() -> invalidSession("Your session has expired."));
    }

    Optional<UUID> principal(String token) {
        if (!validToken(token)) {
            return Optional.empty();
        }
        return jdbc.sql("""
                SELECT account_id FROM auth_sessions WHERE access_hash = :hash
                    AND access_expires_at > CURRENT_TIMESTAMP AND refresh_expires_at > CURRENT_TIMESTAMP
                """).param("hash", ContentHash.sha256(token)).query(UUID.class).optional();
    }

    Account account(UUID id) {
        return jdbc.sql("SELECT id, email FROM accounts WHERE id = :id").param("id", id)
                .query((row, number) -> new Account(row.getObject("id", UUID.class), row.getString("email")))
                .optional().orElseThrow(() -> invalidSession("Your session has expired."));
    }

    @Transactional
    public void logout(String access, String refresh) {
        if (validToken(access)) {
            jdbc.sql("DELETE FROM auth_sessions WHERE access_hash = :hash")
                    .param("hash", ContentHash.sha256(access)).update();
        }
        if (validToken(refresh)) {
            jdbc.sql("DELETE FROM auth_sessions WHERE refresh_hash = :hash")
                    .param("hash", ContentHash.sha256(refresh)).update();
        }
    }

    private Session issue(Account account, Instant refreshExpires) {
        String access = token();
        String refresh = token();
        Instant accessExpires = Instant.now().plus(properties.accessTtl());
        jdbc.sql("DELETE FROM auth_sessions WHERE account_id = :account AND refresh_expires_at <= CURRENT_TIMESTAMP")
                .param("account", account.id()).update();
        jdbc.sql("""
                INSERT INTO auth_sessions (id, account_id, access_hash, refresh_hash, access_expires_at, refresh_expires_at)
                VALUES (:id, :account, :access, :refresh, :accessExpires, :refreshExpires)
                """).param("id", UUID.randomUUID()).param("account", account.id()).param("access", ContentHash.sha256(access))
                .param("refresh", ContentHash.sha256(refresh)).param("accessExpires", atUtc(accessExpires))
                .param("refreshExpires", atUtc(refreshExpires)).update();
        return new Session(account, access, refresh, accessExpires, refreshExpires);
    }

    private static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean validToken(String token) {
        return token != null && TOKEN.matcher(token).matches();
    }

    private static OffsetDateTime atUtc(Instant value) {
        return value.atOffset(ZoneOffset.UTC);
    }

    private static String normalizedEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static void validatePassword(String password) {
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a password of 12 or more characters and at most 72 UTF-8 bytes.");
        }
    }

    private static ResponseStatusException invalidSession(String message) {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, message);
    }

    record Account(UUID id, String email) {}
    record Session(Account account, String access, String refresh, Instant accessExpires, Instant refreshExpires) {
        @Override
        public String toString() {
            return "Session[accountId=" + account.id() + "]";
        }
    }
    private record Credentials(Account account, String hash) {
        @Override
        public String toString() {
            return "Credentials[accountId=" + account.id() + "]";
        }
    }
}
