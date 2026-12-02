package com.lumora.application.auth;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import com.lumora.application.port.out.AccessTokenIssuer;
import com.lumora.application.port.out.PasswordHasher;
import com.lumora.application.port.out.UserRepository;
import com.lumora.domain.user.User;
import com.lumora.domain.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordHasher passwords = mock(PasswordHasher.class);
    private final AccessTokenIssuer tokens = mock(AccessTokenIssuer.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    private AuthService auth;
    private static final String PASSWORD = "local-test-password";

    @BeforeEach
    void setup() {
        when(passwords.hash(anyString())).thenReturn("test-hash");
        auth = new AuthService(users, passwords, tokens, clock);
    }

    @Test
    void normalizesEmailAndAssignsOnlyUserRoleWithoutReturningTheHash() {
        var profile = auth.register("  Person@Example.COM  ", PASSWORD);
        var captured = ArgumentCaptor.forClass(User.class);
        verify(users).insert(captured.capture());
        assertThat(captured.getValue().email()).isEqualTo("person@example.com");
        assertThat(captured.getValue().passwordHash()).isEqualTo("test-hash");
        assertThat(profile.role()).isEqualTo(UserRole.USER);
        assertThat(profile.createdAt()).isEqualTo(clock.instant());
        assertThat(captured.getValue().toString()).doesNotContain(PASSWORD, "test-hash", "person@example.com");
        verifyNoInteractions(tokens);
    }

    @Test
    void unknownUserStillVerifiesPasswordButNeverIssuesToken() {
        when(users.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> auth.login("unknown@example.com", PASSWORD))
                .isInstanceOfSatisfying(AuthFailure.class,
                        failure -> assertThat(failure.reason()).isEqualTo(AuthFailure.Reason.INVALID_CREDENTIALS));
        verify(passwords).matches(PASSWORD, "test-hash");
        verifyNoInteractions(tokens);
    }

    @Test
    void validLoginIssuesTokenFromStoredIdentity() {
        var user = new User(UUID.randomUUID(), "person@example.com", "stored-hash", UserRole.USER, clock.instant());
        when(users.findByEmail(user.email())).thenReturn(Optional.of(user));
        when(passwords.matches(PASSWORD, "stored-hash")).thenReturn(true);
        when(tokens.issue(user)).thenReturn(new AccessTokenIssuer.IssuedToken("test-token", 900));
        var result = auth.login(user.email(), PASSWORD);
        assertThat(result.user().id()).isEqualTo(user.id());
        assertThat(result.expiresIn()).isEqualTo(900);
        assertThat(result.toString()).doesNotContain("test-token");
    }

    @Test
    void invalidPasswordNeverReachesPersistence() {
        assertThatThrownBy(() -> auth.register("person@example.com", "short"))
                .isInstanceOf(AuthFailure.class);
        verifyNoInteractions(users, tokens);
    }

    @Test
    void currentUserUsesOnlyTrustedSubjectAndRejectsDeletedUsers() {
        var subject = UUID.randomUUID();
        when(users.findById(subject)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> auth.currentUser(subject)).isInstanceOfSatisfying(AuthFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AuthFailure.Reason.UNAUTHENTICATED));
        verify(users).findById(subject);
    }
}
