package com.lumora.adapters.out.persistence;

import java.util.Optional;
import java.util.UUID;
import com.lumora.application.auth.AuthFailure;
import com.lumora.application.port.out.UserRepository;
import com.lumora.domain.user.User;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaUserRepository implements UserRepository {
    private final SpringDataUserRepository delegate;

    public JpaUserRepository(SpringDataUserRepository delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public void insert(User user) {
        int inserted = delegate.insertIfAbsent(user.id(), user.email(), user.passwordHash(),
                user.role().name(), user.createdAt());
        if (inserted == 0) {
            throw new AuthFailure(AuthFailure.Reason.EMAIL_ALREADY_EXISTS);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String normalizedEmail) {
        return delegate.findByEmail(normalizedEmail).map(UserEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findById(UUID id) {
        return delegate.findById(id).map(UserEntity::toDomain);
    }
}
