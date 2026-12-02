package com.lumora.adapters.out.persistence;

import java.time.Instant;
import java.util.UUID;
import com.lumora.domain.user.User;
import com.lumora.domain.user.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users", schema = "lumora")
class UserEntity {
    @Id
    private UUID id;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserRole role;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected UserEntity() {}

    User toDomain() {
        return new User(id, email, passwordHash, role, createdAt);
    }
}
