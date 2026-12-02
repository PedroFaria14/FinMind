package com.lumora.domain.user;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {
    @Test
    void rejectsMissingBlankAndShortPasswords() {
        assertThat(PasswordPolicy.accepts(null)).isFalse();
        assertThat(PasswordPolicy.accepts(" ".repeat(20))).isFalse();
        assertThat(PasswordPolicy.accepts("a".repeat(11))).isFalse();
    }

    @Test
    void enforcesUtf8BytesInsteadOfSilentlyTruncating() {
        assertThat(PasswordPolicy.accepts("é".repeat(36))).isTrue();
        assertThat(PasswordPolicy.accepts("é".repeat(37))).isFalse();
        assertThat(PasswordPolicy.accepts("a".repeat(72))).isTrue();
        assertThat(PasswordPolicy.accepts("a".repeat(73))).isFalse();
    }

    @Test
    void countsUnicodeCodePointsAndRejectsUnpairedSurrogates() {
        assertThat(PasswordPolicy.accepts("😀".repeat(11))).isFalse();
        assertThat(PasswordPolicy.accepts("😀".repeat(12))).isTrue();
        assertThat(PasswordPolicy.accepts("a".repeat(12) + '\uD800')).isFalse();
    }
}
