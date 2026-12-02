package com.lumora.domain.user;

import java.nio.charset.StandardCharsets;

/** Enforces BCrypt input limits without trimming, normalizing or truncating secrets. */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    public static boolean accepts(String password) {
        return password != null && !password.isBlank()
                && password.length() <= 72
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.codePointCount(0, password.length()) >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
