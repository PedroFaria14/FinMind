package com.lumora.adapters.out.ai;

import com.lumora.AudioFixtures;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.infrastructure.assistant.ProviderErrorHandler;
import com.lumora.infrastructure.audio.AudioResponseLimit;
import com.lumora.domain.audio.AudioFormats;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.*;
import static org.assertj.core.api.Assertions.*;

/** Real SDK codecs against local HTTP fixtures. No network request is allowed. */
class OpenAiAudioProviderTest {
    private final OpenAiHttpFixture server = new OpenAiHttpFixture();
    private final org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer transport = com.lumora.infrastructure.assistant.ProviderHttpTransport.audio(java.time.Duration.ofSeconds(2));
    private final OpenAiAudioProvider provider = new OpenAiAudioProvider(
            OpenAiAudioTranscriptionModel.builder().options(OpenAiAudioTranscriptionOptions.builder().baseUrl("https://audio-test.invalid/v1").apiKey("local-http-stub-only")
                    .model("stt-fixture").maxRetries(0).responseFormat(com.openai.models.audio.AudioResponseFormat.TEXT).build()).httpClientBuilderCustomizer(transport).httpClientBuilderCustomizer(server).build(),
            OpenAiAudioSpeechModel.builder().options(OpenAiAudioSpeechOptions.builder().baseUrl("https://audio-test.invalid/v1").apiKey("local-http-stub-only")
                    .model("tts-fixture").maxRetries(0).voice("alloy").responseFormat(OpenAiAudioSpeechOptions.AudioResponseFormat.MP3).build()).httpClientBuilderCustomizer(transport).httpClientBuilderCustomizer(server).build());
    @Test void sendsMultipartWithControlledFilenameAndReturnsEditableText() {
        server.respond("/v1/audio/transcriptions", 200, "text/plain", "editable transcript".getBytes(), text -> assertThat(text).contains("filename=\"recording.wav\""));
        assertThat(provider.transcribe(AudioFixtures.wav(16000))).isEqualTo("editable transcript"); server.verify();
    }
    @Test void requestsMp3ForServerControlledText() {
        server.respond("/v1/audio/speech", 200, "audio/mpeg", AudioFixtures.mp3(), text -> {
            var body = new tools.jackson.databind.ObjectMapper().readTree(text);
            assertThat(body.get("model").asText()).isEqualTo("tts-fixture");
            assertThat(body.get("input").asText()).isEqualTo("controlled reply");
            assertThat(body.get("voice").asText()).isEqualTo("alloy");
            assertThat(body.get("response_format").asText()).isEqualTo("mp3");
        });
        assertThat(provider.speak("controlled reply")).isEqualTo(AudioFixtures.mp3()); server.verify();
    }
    @Test void errorBodiesAreSanitizedAndNotRetried() {
        server.respond("/v1/audio/transcriptions", 500, "application/json", "private-audio-marker");
        assertThatThrownBy(() -> provider.transcribe(AudioFixtures.wav(16000))).isInstanceOf(AssistantFailure.class).hasMessageNotContaining("private-audio-marker");
        server.verify();
    }
    @Test void oversizedExternalResponseIsStoppedBeforeSdkBuffering() {
        server.respond("/v1/audio/speech", 200, "application/octet-stream", new byte[AudioFormats.MAX_BYTES + 1], ignored -> {});
        assertThatThrownBy(() -> provider.speak("reply")).isInstanceOfSatisfying(AssistantFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE)); server.verify();
    }
}
