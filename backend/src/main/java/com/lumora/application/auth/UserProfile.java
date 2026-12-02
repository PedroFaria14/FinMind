package com.lumora.application.auth;

import java.time.Instant;
import java.util.UUID;
import com.lumora.domain.user.User;
import com.lumora.domain.user.UserRole;

public record UserProfile(UUID id, String email, UserRole role, Instant createdAt) {
    public static UserProfile from(User user) {
        return new UserProfile(user.id(), user.email(), user.role(), user.createdAt());
    }

    @Override
    public String toString() {
        return "UserProfile[redacted]";
    }
}
