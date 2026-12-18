package com.example.airepo.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface RepositoryStore extends JpaRepository<RegisteredRepository, UUID> {
}
