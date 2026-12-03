package com.lumora.adapters.out.ai;

import java.io.IOException;
import com.lumora.domain.assistant.AssistantFailure;
import okhttp3.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

/** Checks the bounded original envelope before the SDK can discard unsupported tool types. */
public final class ChatResponseGuard implements Interceptor {
    private final JsonMapper json = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    @Override public Response intercept(Chain chain) throws IOException {
        var response = chain.proceed(chain.request());
        try (var body = response.body()) {
            if (body == null) throw invalid();
            // AudioResponseLimit is inside this interceptor, so bytes() is already bounded.
            byte[] bytes = body.bytes();
            try {
                var root = json.readTree(bytes);
                var choices = root == null ? null : root.get("choices");
                if (choices == null || !choices.isArray() || choices.size() != 1) throw invalid();
                var message = choices.get(0).get("message");
                if (message == null || !message.isObject()) throw invalid();
                var legacy = message.get("function_call");
                if (legacy != null && !legacy.isNull()) throw invalid();
                var calls = message.get("tool_calls");
                if (calls != null && !calls.isNull()) {
                    if (!calls.isArray() || calls.size() > 1) throw invalid();
                    for (var call : calls) {
                        var function = call.get("function");
                        if (!"function".equals(call.path("type").asText()) || function == null || !function.isObject()
                                || !RestrictedToolCallingManager.supportsTool(function.path("name").asText())
                                || !function.path("arguments").isTextual()) throw invalid();
                    }
                }
            } catch (JacksonException exception) { throw invalid(); }
            return response.newBuilder().body(ResponseBody.create(bytes, body.contentType())).build();
        }
    }

    private static AssistantFailure invalid() { return new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE); }
}
