package com.example.airepo.repository;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRepositoryRequest(@NotBlank @Size(max = 200) String url) {}
