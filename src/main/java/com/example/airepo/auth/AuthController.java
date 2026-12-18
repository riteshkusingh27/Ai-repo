package com.example.airepo.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final AuthService service;
    private final AuthCookies cookies;
    private final CookieCsrfTokenRepository csrfTokens;

    AuthController(AuthService service, AuthCookies cookies, CookieCsrfTokenRepository csrfTokens) {
        this.service = service;
        this.cookies = cookies;
        this.csrfTokens = csrfTokens;
    }

    @GetMapping("/csrf")
    Csrf csrf(CsrfToken token) {
        return new Csrf(token.getToken());
    }

    @GetMapping("/me")
    AuthService.Account account() {
        return service.account(CurrentAccount.require());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    AuthService.Account register(@Valid @RequestBody SignIn credentials, HttpServletRequest request, HttpServletResponse response) {
        var session = service.register(credentials.email(), credentials.password());
        csrfTokens.saveToken(null, request, response);
        return apply(response, session);
    }

    @PostMapping("/login")
    AuthService.Account login(@Valid @RequestBody SignIn credentials, HttpServletRequest request, HttpServletResponse response) {
        var session = service.login(credentials.email(), credentials.password());
        csrfTokens.saveToken(null, request, response);
        return apply(response, session);
    }

    @PostMapping("/refresh")
    AuthService.Account refresh(HttpServletRequest request, HttpServletResponse response) {
        return apply(response, service.refresh(cookies.read(request, AuthCookies.REFRESH)));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        service.logout(cookies.read(request, AuthCookies.ACCESS), cookies.read(request, AuthCookies.REFRESH));
        cookies.clear(response);
        csrfTokens.saveToken(null, request, response);
    }

    private AuthService.Account apply(HttpServletResponse response, AuthService.Session session) {
        cookies.write(response, session);
        return session.account();
    }

    record SignIn(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {
        @Override
        public String toString() {
            return "SignIn[credentials redacted]";
        }
    }
    record Csrf(String token) {}
}
