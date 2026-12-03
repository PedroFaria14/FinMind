package com.lumora.adapters.out.ai;

import java.util.*;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.*;
import org.springframework.ai.model.tool.*;
import tools.jackson.databind.json.JsonMapper;

/** Native Gemini envelope validated before mapping into Spring AI's provider-neutral tool flow. */
public final class GeminiChatModel implements ChatModel {
    private final GeminiHttpClient client;
    private final String model;
    private final JsonMapper json = JsonMapper.builder().build();
    public GeminiChatModel(GeminiHttpClient client, String model) { this.client = client; this.model = GeminiHttpClient.model(model); }
    @Override public ChatOptions getOptions() { return ToolCallingChatOptions.builder().build(); }

    @Override public ChatResponse call(Prompt prompt) {
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)) throw GeminiHttpClient.invalid();
        var definitions = ToolCallingManager.builder().build().resolveToolDefinitions(options);
        var declarations = definitions.stream().map(tool -> Map.of("name", tool.name(), "description", tool.description(),
                "parametersJsonSchema", json.readTree(tool.inputSchema()))).toList();
        String system = prompt.getInstructions().stream().filter(m -> m.getMessageType() == MessageType.SYSTEM).map(Message::getText).reduce("", (a,b) -> a + "\n" + b);
        var contents = prompt.getInstructions().stream().filter(m -> m.getMessageType() == MessageType.USER)
                .map(m -> Map.of("role", "user", "parts", List.of(Map.of("text", m.getText())))).toList();
        var response = client.post("models/" + model + ":generateContent", Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))), "contents", contents,
                "tools", List.of(Map.of("functionDeclarations", declarations)),
                "toolConfig", Map.of("functionCallingConfig", Map.of("mode", "AUTO")),
                "generationConfig", Map.of("candidateCount", 1, "maxOutputTokens", 512, "temperature", 0)));
        var candidates = response.path("candidates");
        if (!candidates.isArray() || candidates.size() != 1) throw GeminiHttpClient.invalid();
        var candidate = candidates.get(0);
        if (!"STOP".equals(candidate.path("finishReason").asText())) throw GeminiHttpClient.invalid();
        var parts = candidate.path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty() || parts.size() > 32) throw GeminiHttpClient.invalid();
        var calls = new ArrayList<AssistantMessage.ToolCall>();
        for (var part : parts) {
            if (!part.isObject()) throw GeminiHttpClient.invalid();
            if (!Set.of("text", "functionCall", "thought", "thoughtSignature").containsAll(part.propertyNames())
                    || part.has("text") == part.has("functionCall")) throw GeminiHttpClient.invalid();
            if (part.has("functionCall")) {
                var function = part.get("functionCall"); String name = function.path("name").asText();
                if (!RestrictedToolCallingManager.supportsTool(name) || !function.path("args").isObject() || !calls.isEmpty()) throw GeminiHttpClient.invalid();
                calls.add(new AssistantMessage.ToolCall("gemini-intent", "function", name, function.get("args").toString()));
            } else if (!part.path("text").isTextual()) throw GeminiHttpClient.invalid();
        }
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("").toolCalls(calls).build())));
    }
}
