package com.lumora.infrastructure.security;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class BcryptPasswordHasherTest {
    @Test
    void generatesIndividualSaltsWithCostTwelveAndPreservesWhitespace() {
        var hasher = new BcryptPasswordHasher();
        String raw = " local-test-password ";
        String first = hasher.hash(raw);
        String second = hasher.hash(raw);
        assertThat(first).startsWith("$2a$12$").isNotEqualTo(second);
        assertThat(hasher.matches(raw, first)).isTrue();
        assertThat(hasher.matches(raw.strip(), first)).isFalse();
    }
}
