package com.lumora.domain.user;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Stored identity; HTTP adapters must expose a profile, never this credential-bearing record. */
public record User(UUID id, String email, String passwordHash, UserRole role, Instant createdAt) {
    public User {
        Objects.requireNonNull(id);
        Objects.requireNonNull(email);
        Objects.requireNonNull(passwordHash);
        Objects.requireNonNull(role);
        Objects.requireNonNull(createdAt);
    }

    @Override
    public String toString() {
        return "User[redacted]";
    }
}
