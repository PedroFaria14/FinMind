package com.lumora.application.port.out;

import java.util.Optional;
import java.util.UUID;
import com.lumora.domain.user.User;

public interface UserRepository {
    void insert(User user);
    Optional<User> findByEmail(String normalizedEmail);
    Optional<User> findById(UUID id);
}
