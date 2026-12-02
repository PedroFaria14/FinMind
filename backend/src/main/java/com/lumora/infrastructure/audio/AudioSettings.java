package com.lumora.infrastructure.audio;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("lumora.audio")
public record AudioSettings(String transcriptionModel, String speechModel, String voice,
        @Min(1) @Max(60) int requestsPerMinute, @Min(1) @Max(4) int concurrency,
        @Min(10) @Max(30000) long timeoutMillis) {
    @Override public String toString() { return "AudioSettings[redacted]"; }
}
