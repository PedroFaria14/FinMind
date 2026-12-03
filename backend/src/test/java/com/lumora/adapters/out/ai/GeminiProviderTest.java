package com.lumora.adapters.out.ai;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import com.sun.net.httpserver.HttpServer;
import com.lumora.AudioFixtures;
import com.lumora.domain.assistant.*;
import com.lumora.domain.audio.AudioFormats;
import com.lumora.infrastructure.assistant.GeminiSettings;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

/** Official native REST shapes, real transport, loopback-only and fictional data. */
class GeminiProviderTest {
    private record Reply(int status, String body) {}
    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<JsonNode> requests = new CopyOnWriteArrayList<>();
    private final JsonMapper json = JsonMapper.builder().build();
    private HttpServer server;
    private GeminiHttpClient http;
    private OpenAiAssistantInterpreter interpreter;
    private GeminiAudioProvider audio;
    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/", exchange -> {
            requests.add(json.readTree(exchange.getRequestBody().readNBytes(GeminiHttpClient.MAX_JSON_BYTES + 1)));
            var reply = replies.poll();
            if (reply == null) reply = new Reply(500, "unexpected request");
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("Retry-After", "0");
                exchange.getResponseHeaders().set("Location", "/v1beta/redirected");
                byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(reply.status(), bytes.length); exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        http = new GeminiHttpClient("fixture-key-only", Duration.ofSeconds(2), "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/");
        interpreter = new OpenAiAssistantInterpreter(new GeminiChatModel(http, "fixture-model"));
        audio = new GeminiAudioProvider(http, new GeminiSettings("fixture-key-only", "fixture-model", "fixture-stt", "fixture-tts", "Kore"));
    }
    @AfterEach void stop() { server.stop(0); }
    @Test void capturesOneExpenseWithExactStringsWithoutSecondModelCall() {
        respondChat(List.of(call("proposeExpense", Map.of("amount", "45.00", "categoryName", "Alimentação", "date", "TODAY"))));
        var result = interpreter.interpret("Gastei 45 reais hoje");
        assertThat(result.action()).isEqualTo(AssistantIntent.Action.PROPOSE_EXPENSE); assertThat(result.amount()).isEqualTo("45.00");
        assertThat(requests).hasSize(1); assertThat(replies).isEmpty();
        assertThat(requests.get(0).path("tools").get(0).path("functionDeclarations").size()).isEqualTo(5);
    }
    @Test void proseCannotAssertFinancialCompletion() {
        respondChat(List.of(Map.of("text", "I confirmed the transfer")));
        assertThat(interpreter.interpret("confirm").action()).isEqualTo(AssistantIntent.Action.CLARIFY); assertThat(requests).hasSize(1);
    }
    @Test void unknownMultipleNumericExtraOwnerAndMalformedToolsAreRejected() {
        var balance = call("getBalance", Map.of());
        for (var parts : List.of(List.of(call("confirm", Map.of())), List.of(balance, balance), List.of(Map.of("inlineData", Map.of())),
                List.of(call("getBalance", Map.of("userId", "untrusted"))), List.of(call("proposeExpense", Map.of("amount", 45, "categoryName", "Food", "date", "TODAY"))))) {
            respondChat(parts); invalid(() -> interpreter.interpret("private-marker"));
        }
        assertThat(requests).hasSize(5); assertThat(replies).isEmpty();
    }
    @ParameterizedTest @ValueSource(ints = {408, 503, 307})
    void transportDoesNotRetryOrFollowRedirectsAndDiscardsErrorBodies(int code) {
        replies.add(new Reply(code, "private-provider-marker"));
        assertThatThrownBy(() -> interpreter.interpret("fictional command"))
                .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.PROVIDER_UNAVAILABLE))
                .hasMessageNotContaining("private-provider-marker");
        assertThat(requests).hasSize(1);
    }
    @Test void malformedDuplicateAndExcessiveEnvelopesFailClosed() {
        for (String body : List.of("{}", "{\"candidates\":[],\"candidates\":[]}", "x".repeat(GeminiHttpClient.MAX_JSON_BYTES + 1))) {
            replies.add(new Reply(200, body)); invalid(() -> interpreter.interpret("private-marker"));
        }
        assertThat(requests).hasSize(3);
    }
    @Test void inlineVerbatimTranscriptionIsEditableAndDoesNotSendAChatOrStoreAudio() {
        respondOutput(List.of(Map.of("type", "text", "text", "Gastei quarenta e cinco reais")));
        var wav = AudioFixtures.wav(16000);
        assertThat(audio.transcribe(wav)).isEqualTo("Gastei quarenta e cinco reais");
        assertThat(requests).hasSize(1); var request = requests.get(0);
        assertThat(request.path("store").asBoolean()).isFalse();
        assertThat(request.path("generation_config").path("transcription_config").path("mode").path("type").asText()).isEqualTo("verbatim");
        assertThat(Base64.getDecoder().decode(request.path("input").get(0).path("data").asText())).isEqualTo(wav);
        assertThat(request.toString()).doesNotContain("file_uri", "functionDeclarations", "source_text");
    }
    @Test void speechIsAValidatedWavFromControlledTextWithoutStorage() {
        var wav = speechWav(); respondOutput(List.of(Map.of("type", "audio", "mime_type", "audio/wav", "data", Base64.getEncoder().encodeToString(wav))));
        assertThat(audio.speak("Consulta realizada.")).isEqualTo(wav); assertThat(requests).hasSize(1);
        assertThat(requests.get(0).path("store").asBoolean()).isFalse();
        assertThat(requests.get(0).path("response_format").path("mime_type").asText()).isEqualTo("audio/wav");
    }
    @Test void speechWithFalseMimeOrInvalidBytesCannotReachPlayback() {
        for (String mime : List.of("audio/mpeg", "audio/wav")) {
            respondOutput(List.of(Map.of("type", "audio", "mime_type", mime, "data", Base64.getEncoder().encodeToString("not audio".getBytes()))));
            invalid(() -> audio.speak("controlled reply"));
        }
    }
    @Test void providerEndpointCannotBeRedirectedToAnArbitraryHost() {
        assertThatThrownBy(() -> new GeminiHttpClient("fixture", Duration.ofSeconds(1), "http://untrusted.invalid/"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GeminiHttpClient.model("../../untrusted")).isInstanceOf(IllegalStateException.class);
    }
    private Map<String, Object> call(String name, Map<String, ?> arguments) { return Map.of("functionCall", Map.of("name", name, "args", arguments)); }
    private void respondChat(List<? extends Map<String, ?>> parts) {
        replies.add(new Reply(200, json.writeValueAsString(Map.of("candidates", List.of(Map.of("finishReason", "STOP", "content", Map.of("parts", parts)))))));
    }
    private void respondOutput(List<Map<String, String>> parts) {
        replies.add(new Reply(200, json.writeValueAsString(Map.of("status", "completed", "steps", List.of(Map.of("type", "model_output", "content", parts))))));
    }
    private void invalid(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE));
    }
    static byte[] speechWav() {
        byte[] bytes = AudioFixtures.wav(24000);
        java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(24, 24000).putInt(28, 48000);
        AudioFormats.speechWav(bytes); return bytes;
    }
}
