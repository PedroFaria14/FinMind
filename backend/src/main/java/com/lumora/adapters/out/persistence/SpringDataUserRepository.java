package com.lumora.adapters.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataUserRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByEmail(String email);

    // Avoid exception-based duplicate handling: PostgreSQL errors can log email values in DETAIL.
    @Modifying
    @Query(value = """
            INSERT INTO lumora.users (id, email, password_hash, role, created_at)
            VALUES (:id, :email, :hash, :role, :createdAt)
            ON CONFLICT (email) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id, @Param("email") String email,
                       @Param("hash") String hash, @Param("role") String role,
                       @Param("createdAt") Instant createdAt);
}
