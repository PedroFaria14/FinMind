package com.lumora.infrastructure.assistant;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("lumora.gemini")
public record GeminiSettings(String apiKey, String model, String transcriptionModel, String speechModel, String voice) {
    @Override public String toString() { return "GeminiSettings[redacted]"; }
}
