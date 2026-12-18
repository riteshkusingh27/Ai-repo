package com.example.airepo.repository;

import com.example.airepo.testsupport.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RepositoryServiceTests {

    private final RepositoryStore store = mock(RepositoryStore.class);
    private final RepositoryService service = new RepositoryService(store);

    @BeforeEach
    void signInAsAnAccount() {
        TestAccount.signIn();
    }

    @AfterEach
    void clearAccount() {
        TestAccount.clear();
    }

    @Test
    void normalizesUrlsAndStartsPending() {
        when(store.saveAndFlush(any(RegisteredRepository.class))).thenAnswer(call -> call.getArgument(0));

        var result = service.register("https://GitHub.com/Some-Owner/Sample.git/");

        assertThat(result.url()).isEqualTo("https://github.com/some-owner/sample");
        assertThat(result.status()).isEqualTo(RepositoryStatus.PENDING);
    }

    @Test
    void rejectsUnsupportedUrlsBeforePersistence() {
        for (String url : new String[]{"https://github.com.evil.example/a/b", "https://github.com/a/%2fb",
                "https://github.com/a/b/tree/main", "https://someone@github.com/a/b", "https://github.com/a/.."}) {
            assertThatThrownBy(() -> service.register(url))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            failure -> assertThat(failure.getStatusCode().value()).isEqualTo(400));
        }
        verifyNoInteractions(store);
    }

    @Test
    void mapsUniqueConstraintViolationsToConflict() {
        when(store.saveAndFlush(any(RegisteredRepository.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThatThrownBy(() -> service.register("https://github.com/some-owner/sample"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        failure -> assertThat(failure.getStatusCode().value()).isEqualTo(409));
    }
}
