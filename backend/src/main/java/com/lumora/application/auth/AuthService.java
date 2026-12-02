package com.lumora.application.auth;

import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import com.lumora.application.port.out.AccessTokenIssuer;
import com.lumora.application.port.out.PasswordHasher;
import com.lumora.application.port.out.UserRepository;
import com.lumora.domain.user.PasswordPolicy;
import com.lumora.domain.user.User;
import com.lumora.domain.user.UserRole;

/** Use cases shared independently of HTTP, JPA and Spring Security. */
public final class AuthService {
    private final UserRepository users;
    private final PasswordHasher passwords;
    private final AccessTokenIssuer tokens;
    private final Clock clock;
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordHasher passwords, AccessTokenIssuer tokens, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.clock = clock;
        // Unknown users still execute one real password verification; never short-circuit lookup failures.
        this.dummyHash = passwords.hash(UUID.randomUUID().toString());
    }

    public UserProfile register(String email, String password) {
        validatePassword(password);
        var user = new User(UUID.randomUUID(), normalizeEmail(email), passwords.hash(password),
                UserRole.USER, clock.instant());
        users.insert(user);
        return UserProfile.from(user);
    }

    public LoginResult login(String email, String password) {
        validatePassword(password);
        var user = users.findByEmail(normalizeEmail(email));
        boolean valid = passwords.matches(password, user.map(User::passwordHash).orElse(dummyHash));
        if (user.isEmpty() || !valid) {
            throw new AuthFailure(AuthFailure.Reason.INVALID_CREDENTIALS);
        }
        var token = tokens.issue(user.get());
        return new LoginResult(token.value(), "Bearer", token.expiresIn(), UserProfile.from(user.get()));
    }

    public UserProfile currentUser(UUID subject) {
        return users.findById(subject).map(UserProfile::from)
                .orElseThrow(() -> new AuthFailure(AuthFailure.Reason.UNAUTHENTICATED));
    }

    private static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static void validatePassword(String password) {
        if (!PasswordPolicy.accepts(password)) {
            throw new AuthFailure(AuthFailure.Reason.INVALID_PASSWORD);
        }
    }

    public record LoginResult(String accessToken, String tokenType, long expiresIn, UserProfile user) {
        @Override
        public String toString() {
            return "LoginResult[redacted]";
        }
    }
}
