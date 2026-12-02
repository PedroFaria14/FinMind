package com.lumora.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.lumora.application.auth.AuthService;
import com.lumora.application.port.out.AccessTokenIssuer;
import com.lumora.application.port.out.PasswordHasher;
import com.lumora.application.port.out.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({JwtSettings.class, RateLimitSettings.class})
public class AuthConfiguration {
    @Bean
    Clock authClock() {
        return Clock.systemUTC();
    }

    @Bean
    SecretKey jwtSigningKey(JwtSettings settings) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(settings.secretBase64());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("JWT signing key must be valid Base64 with at least 32 decoded bytes");
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT signing key must contain at least 32 decoded bytes");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey key, JwtSettings settings, Clock clock) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        var timestamps = new JwtTimestampValidator(Duration.ofSeconds(30));
        timestamps.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
                new JwtIssuerValidator(settings.issuer()), jwt -> {
                    boolean validSubject;
                    try {
                        validSubject = UUID.fromString(jwt.getSubject()).toString().equals(jwt.getSubject());
                    } catch (RuntimeException exception) {
                        validSubject = false;
                    }
                    Object roles = jwt.getClaim("roles");
                    boolean validRoles = roles instanceof java.util.List<?> values
                            && values.size() <= 8 && values.stream().allMatch(String.class::isInstance);
                    boolean valid = validSubject && validRoles && "JWT".equals(jwt.getHeaders().get("typ"))
                            && jwt.getAudience() != null && jwt.getAudience().contains(settings.audience())
                            && jwt.getIssuedAt() != null && jwt.getExpiresAt() != null
                            && jwt.getNotBefore() != null
                            && !jwt.getIssuedAt().isAfter(clock.instant().plusSeconds(30))
                            && jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
                            && Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).getSeconds() <= 900;
                    return valid ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(
                            new OAuth2Error("invalid_token", "Invalid access token claims", null));
                }));
        return decoder;
    }

    @Bean
    AccessTokenIssuer accessTokenIssuer(JwtEncoder encoder, JwtSettings settings, Clock clock) {
        return new JwtAccessTokenIssuer(encoder, settings, clock);
    }

    @Bean
    AuthService authService(UserRepository users, PasswordHasher passwords, AccessTokenIssuer tokens, Clock clock) {
        return new AuthService(users, passwords, tokens, clock);
    }
}
