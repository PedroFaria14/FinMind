package com.lumora.adapters.out.ai;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.springframework.ai.openai.http.okhttp.*;
import static org.assertj.core.api.Assertions.*;

/** Real official SDK encoding/decoding, but every HTTP exchange terminates in-process. */
final class OpenAiHttpFixture implements OpenAiHttpClientBuilderCustomizer {
    private record Expected(String path, int code, String contentType, byte[] body, Consumer<String> check) {}
    private final Queue<Expected> pending = new ArrayDeque<>();
    void respond(String path, int code, String type, String text) { respond(path, code, type, text.getBytes(StandardCharsets.UTF_8), ignored -> {}); }
    void respond(String path, int code, String type, byte[] body, Consumer<String> check) { pending.add(new Expected(path, code, type, body, check)); }
    void verify() { assertThat(pending).as("All expected HTTP requests must be consumed").isEmpty(); }
    void reset() { verify(); }
    @Override public void customize(SpringAiOpenAiHttpClient.Builder builder) {
        builder.interceptor(chain -> {
            var expected = pending.poll(); assertThat(expected).as("Unexpected SDK request; network is never used").isNotNull();
            var request = chain.request(); assertThat(request.url().encodedPath()).isEqualTo(expected.path()); assertThat(request.method()).isEqualTo("POST");
            assertThat(request.body()).isNotNull();
            assertThat(request.body().contentType().toString()).startsWith(expected.path().endsWith("/transcriptions") ? "multipart/form-data" : "application/json");
            var buffer = new okio.Buffer(); if (request.body() != null) request.body().writeTo(buffer); expected.check().accept(buffer.readUtf8());
            return new okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(expected.code()).message("in-process fixture")
                    .body(okhttp3.ResponseBody.create(expected.body(), okhttp3.MediaType.get(expected.contentType()))).build();
        });
    }
}
