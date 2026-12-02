package com.lumora.infrastructure.security;

import java.util.Base64;
import com.lumora.TestKeys;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AuthConfigurationTest {
    @Test
    void consecutiveLoginsHaveDistinctTokensEvenWithinTheSameSecond() {
        var config = new AuthConfiguration();
        var settings = new JwtSettings(TestKeys.JWT_SECRET, "lumora-api", "lumora-web");
        var encoder = config.jwtEncoder(config.jwtSigningKey(settings));
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-01T12:00:00Z"), java.time.ZoneOffset.UTC);
        var issuer = new JwtAccessTokenIssuer(encoder, settings, clock);
        var user = new com.lumora.domain.user.User(java.util.UUID.randomUUID(), "test@example.com", "test-hash",
                com.lumora.domain.user.UserRole.USER, clock.instant());
        assertThat(issuer.issue(user).value()).isNotEqualTo(issuer.issue(user).value());
    }

    @Test
    void refusesMalformedOrShortSigningKeysWithoutEchoingTheirValues() {
        var config = new AuthConfiguration();
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        for (String value : new String[]{"not-valid-base64!", shortKey}) {
            assertThatThrownBy(() -> config.jwtSigningKey(new JwtSettings(value, "issuer", "audience")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageNotContaining(value);
        }
        assertThat(config.jwtSigningKey(new JwtSettings(TestKeys.JWT_SECRET, "issuer", "audience")).getEncoded())
                .hasSize(64);
    }
}
