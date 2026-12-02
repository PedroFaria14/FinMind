package com.lumora.infrastructure.assistant;

import com.lumora.domain.assistant.AssistantCommand.Mode;
import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("lumora.assistant")
public record AssistantSettings(@NotNull Mode mode, String apiKey, String model,
        @Min(1) @Max(100) int requestsPerMinute, @Min(1) @Max(4) int concurrency,
        @Min(10) @Max(30000) long timeoutMillis) {
    @Override public String toString() { return "AssistantSettings[redacted]"; }
}
