package com.lumora.adapters.out.ai;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
import com.lumora.AudioFixtures;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.infrastructure.assistant.ProviderHttpTransport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.openai.*;
import static org.assertj.core.api.Assertions.*;

/** Actual OkHttp transport against loopback only, including its follow-up/recovery layer. */
class ProviderTransportTest {
    @ParameterizedTest
    @ValueSource(ints = {408, 503, 307, 0})
    void sentChatSpeechAndMultipartPostsAreNeverReplayed(int status) throws Exception {
        var counts = new ConcurrentHashMap<String, AtomicInteger>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/", exchange -> {
            counts.computeIfAbsent(exchange.getRequestURI().getPath(), ignored -> new AtomicInteger()).incrementAndGet();
            exchange.getRequestBody().transferTo(java.io.OutputStream.nullOutputStream());
            try (exchange) {
                if (status == 0) return; // Close after consuming the sent POST, without a response.
                exchange.getResponseHeaders().set("Retry-After", "0");
                exchange.getResponseHeaders().set("Location", "/v1/redirected");
                byte[] bytes = "private-provider-marker".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, bytes.length); exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            var timeout = Duration.ofSeconds(2);
            var interpreter = chat(url, timeout); var audio = audio(url, timeout);
            for (Runnable operation : new Runnable[] {() -> interpreter.interpret("fictional command"),
                    () -> audio.speak("controlled reply"), () -> audio.transcribe(AudioFixtures.wav(16000))}) {
                assertThatThrownBy(operation::run)
                        .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.PROVIDER_UNAVAILABLE))
                        .hasMessageNotContaining("private-provider-marker");
            }
            assertThat(counts.keySet()).containsExactlyInAnyOrder("/v1/chat/completions", "/v1/audio/speech", "/v1/audio/transcriptions");
            for (var count : counts.values()) assertThat(count.get()).isEqualTo(1);
        } finally { server.stop(0); }
    }

    @Test
    void actualTransportDeadlineStopsWaitingForSlowHeaders() throws Exception {
        var requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/audio/speech", exchange -> {
            requests.incrementAndGet(); exchange.getRequestBody().transferTo(java.io.OutputStream.nullOutputStream());
            try (exchange) {
                try { Thread.sleep(1500); } catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                // Without the transport deadline this is a successful call, not an error
                // caused merely by the fixture closing the socket without headers.
                var bytes = AudioFixtures.mp3();
                exchange.getResponseHeaders().set("Content-Type", "audio/mpeg");
                try {
                    exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes);
                } catch (java.io.IOException expectedAfterClientTimeout) { /* Client already cancelled. */ }
            }
        });
        server.start();
        try {
            var audio = audio("http://127.0.0.1:" + server.getAddress().getPort() + "/v1", Duration.ofMillis(300));
            long started = System.nanoTime();
            assertThatThrownBy(() -> audio.speak("controlled reply")).isInstanceOf(AssistantFailure.class);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
            assertThat(requests.get()).isEqualTo(1);
        } finally { server.stop(0); }
    }

    private OpenAiAssistantInterpreter chat(String url, Duration timeout) {
        return new OpenAiAssistantInterpreter(OpenAiChatModel.builder()
                .options(OpenAiChatOptions.builder().baseUrl(url).apiKey("loopback-fixture-only").model("fixture")
                        .maxRetries(0).timeout(timeout).parallelToolCalls(false).store(false).build())
                .httpClientBuilderCustomizer(ProviderHttpTransport.chat(timeout)).build());
    }

    private OpenAiAudioProvider audio(String url, Duration timeout) {
        return new OpenAiAudioProvider(OpenAiAudioTranscriptionModel.builder()
                .options(OpenAiAudioTranscriptionOptions.builder().baseUrl(url).apiKey("loopback-fixture-only").model("fixture")
                        .maxRetries(0).timeout(timeout).responseFormat(com.openai.models.audio.AudioResponseFormat.TEXT).build())
                .httpClientBuilderCustomizer(ProviderHttpTransport.audio(timeout)).build(), OpenAiAudioSpeechModel.builder()
                .options(OpenAiAudioSpeechOptions.builder().baseUrl(url).apiKey("loopback-fixture-only").model("fixture")
                        .maxRetries(0).timeout(timeout).voice("alloy").responseFormat(OpenAiAudioSpeechOptions.AudioResponseFormat.MP3).build())
                .httpClientBuilderCustomizer(ProviderHttpTransport.audio(timeout)).build());
    }
}
