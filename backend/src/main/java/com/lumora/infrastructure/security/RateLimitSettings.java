package com.lumora.infrastructure.security;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("lumora.security.rate-limit")
public record RateLimitSettings(
        @Min(1) @Max(1000) int loginAttempts,
        @Min(1) @Max(86400) int loginWindowSeconds,
        @Min(1) @Max(1000) int registerAttempts,
        @Min(1) @Max(86400) int registerWindowSeconds,
        @Min(1) @Max(10000) int maxEntries) {}
