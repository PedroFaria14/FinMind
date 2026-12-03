package com.lumora.adapters.out.ai;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.domain.audio.AudioFormats;
import okhttp3.*;
import okio.BufferedSink;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Stateless native Gemini REST transport. No SDK retries, redirects, Files API or content logging. */
public final class GeminiHttpClient {
    public static final int MAX_JSON_BYTES = ((AudioFormats.MAX_BYTES + 2) / 3) * 4 + 65_536;
    private final String baseUrl;
    private final String apiKey;
    private final OkHttpClient http;
    private final JsonMapper json = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    public GeminiHttpClient(String apiKey, Duration timeout) { this(apiKey, timeout, "https://generativelanguage.googleapis.com/v1beta/"); }
    public GeminiHttpClient(String apiKey, Duration timeout, String baseUrl) {
        var uri = URI.create(baseUrl);
        boolean official = "https".equals(uri.getScheme()) && "generativelanguage.googleapis.com".equals(uri.getHost()) && uri.getPort() == -1;
        boolean loopback = "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost());
        if ((!official && !loopback) || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null || !baseUrl.endsWith("/")) {
            throw new IllegalArgumentException("Gemini requires the official HTTPS endpoint or a loopback fixture");
        }
        if (apiKey == null || apiKey.isBlank()) throw new IllegalStateException("GEMINI_API_KEY is required in GEMINI mode");
        this.baseUrl = baseUrl; this.apiKey = apiKey;
        http = new OkHttpClient.Builder().retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false)
                .callTimeout(timeout).connectTimeout(timeout).readTimeout(timeout).writeTimeout(timeout).build();
    }

    public JsonNode post(String path, Object payload) {
        if (!path.equals("interactions") && !path.matches("models/[A-Za-z0-9._-]{1,100}:generateContent")) throw invalid();
        byte[] bytes = json.writeValueAsBytes(payload);
        RequestBody body = new RequestBody() {
            @Override public MediaType contentType() { return MediaType.get("application/json; charset=utf-8"); }
            @Override public long contentLength() { return bytes.length; }
            @Override public boolean isOneShot() { return true; }
            @Override public void writeTo(BufferedSink sink) throws IOException { sink.write(bytes); }
        };
        var request = new Request.Builder().url(baseUrl + path).header("x-goog-api-key", apiKey).post(body).build();
        try (var response = http.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
            var responseBody = response.body();
            if (responseBody == null || responseBody.contentLength() > MAX_JSON_BYTES) throw invalid();
            byte[] data = responseBody.byteStream().readNBytes(MAX_JSON_BYTES + 1);
            if (data.length > MAX_JSON_BYTES) throw invalid();
            var result = json.readTree(data);
            if (result == null || !result.isObject()) throw invalid();
            return result;
        } catch (JacksonException exception) { throw invalid(); }
        catch (IOException exception) { throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE); }
    }
    public static String model(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,100}")) throw new IllegalStateException("A supported Gemini model ID is required");
        return value;
    }
    static AssistantFailure invalid() { return new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE); }
    @Override public String toString() { return "GeminiHttpClient[redacted]"; }
}
