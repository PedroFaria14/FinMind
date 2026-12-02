package com.lumora.infrastructure.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("lumora.security.jwt")
public record JwtSettings(@NotBlank String secretBase64, @NotBlank String issuer, @NotBlank String audience) {
    @Override
    public String toString() {
        return "JwtSettings[redacted]";
    }
}
