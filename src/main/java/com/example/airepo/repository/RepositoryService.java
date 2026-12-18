package com.example.airepo.repository;

import com.example.airepo.auth.CurrentAccount;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RepositoryService {

    private final RepositoryStore store;

    public RepositoryService(RepositoryStore store) {
        this.store = store;
    }

    @Transactional
    public RepositoryResponse register(String value) {
        GitHubRepositoryUrl url;
        try {
            url = GitHubRepositoryUrl.parse(value);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
        try {
            return RepositoryResponse.from(store.saveAndFlush(new RegisteredRepository(url, CurrentAccount.require())));
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This repository is already registered.", exception);
        }
    }

    @Transactional(readOnly = true)
    public List<RepositoryResponse> list() {
        return store.findAllByAccountId(CurrentAccount.require(), Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(RepositoryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public RepositoryResponse get(UUID id) {
        return RepositoryResponse.from(find(id));
    }

    @Transactional
    public void delete(UUID id) {
        store.delete(find(id));
    }

    private RegisteredRepository find(UUID id) {
        return store.findByIdAndAccountId(id, CurrentAccount.require())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Repository not found."));
    }
}
