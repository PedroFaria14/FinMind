package com.lumora.adapters.out.ai;

import java.util.*;
import com.lumora.application.port.out.AudioProvider;
import com.lumora.domain.audio.AudioFormats;
import com.lumora.infrastructure.assistant.GeminiSettings;
import tools.jackson.databind.JsonNode;

/** Audio remains independent: STT only transcribes, TTS only receives controlled backend text. */
public final class GeminiAudioProvider implements AudioProvider {
    private final GeminiHttpClient client;
    private final GeminiSettings settings;
    public GeminiAudioProvider(GeminiHttpClient client, GeminiSettings settings) { this.client = client; this.settings = settings; }
    @Override public boolean transcriptionAvailable() { return present(settings.transcriptionModel()); }
    @Override public boolean speechAvailable() { return present(settings.speechModel()) && present(settings.voice()); }
    @Override public String transcribe(byte[] wav) {
        var response = client.post("interactions", Map.of("model", GeminiHttpClient.model(settings.transcriptionModel()), "store", false,
                "input", List.of(Map.of("type", "audio", "data", Base64.getEncoder().encodeToString(wav), "mime_type", "audio/wav")),
                "generation_config", Map.of("transcription_config", Map.of("language_codes", List.of("pt-BR"), "mode", Map.of("type", "verbatim")))));
        var text = new StringBuilder();
        for (var part : output(response)) {
            if (!"text".equals(part.path("type").asText()) || !part.path("text").isTextual()) throw GeminiHttpClient.invalid();
            text.append(part.get("text").asText());
            if (text.length() > 2000) throw GeminiHttpClient.invalid();
        }
        return text.toString();
    }
    @Override public byte[] speak(String text) {
        var response = client.post("interactions", Map.of("model", GeminiHttpClient.model(settings.speechModel()), "store", false,
                "input", List.of(Map.of("type", "user_input", "content", List.of(Map.of("type", "text", "text", text)))),
                "response_format", Map.of("type", "audio", "mime_type", "audio/wav", "sample_rate", 24000),
                "generation_config", Map.of("speech_config", List.of(Map.of("voice", settings.voice())))));
        var parts = output(response);
        if (parts.size() != 1 || !"audio".equals(parts.get(0).path("type").asText())
                || !"audio/wav".equals(parts.get(0).path("mime_type").asText()) || !parts.get(0).path("data").isTextual()) throw GeminiHttpClient.invalid();
        try {
            byte[] bytes = Base64.getDecoder().decode(parts.get(0).get("data").asText());
            if (bytes.length > AudioFormats.MAX_BYTES) throw GeminiHttpClient.invalid();
            AudioFormats.speechWav(bytes); return bytes;
        } catch (IllegalArgumentException exception) { throw GeminiHttpClient.invalid(); }
    }
    private List<JsonNode> output(JsonNode response) {
        if (!"completed".equals(response.path("status").asText()) || !response.path("steps").isArray() || response.get("steps").size() > 32) throw GeminiHttpClient.invalid();
        var parts = new ArrayList<JsonNode>();
        for (var step : response.get("steps")) if ("model_output".equals(step.path("type").asText())) {
            if (!step.path("content").isArray()) throw GeminiHttpClient.invalid();
            for (var part : step.get("content")) { if (parts.size() == 32) throw GeminiHttpClient.invalid(); parts.add(part); }
        }
        if (parts.isEmpty()) throw GeminiHttpClient.invalid(); return parts;
    }
    private static boolean present(String value) { return value != null && !value.isBlank(); }
}
