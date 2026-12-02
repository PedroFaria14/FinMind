package com.lumora.adapters.out.ai;

import com.lumora.AudioFixtures;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.infrastructure.assistant.ProviderErrorHandler;
import com.lumora.infrastructure.audio.AudioResponseLimit;
import com.lumora.domain.audio.AudioFormats;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.*;
import org.springframework.ai.openai.api.OpenAiAudioApi;
import org.springframework.http.*;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Real SDK codecs against local HTTP fixtures. No network request is allowed. */
class OpenAiAudioProviderTest {
    private final RestClient.Builder http = RestClient.builder().requestInterceptor(new AudioResponseLimit());
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(http).build();
    private final OpenAiAudioApi api = OpenAiAudioApi.builder().baseUrl("https://audio-test.invalid").apiKey("local-http-stub-only")
            .restClientBuilder(http).responseErrorHandler(new ProviderErrorHandler()).build();
    private final RetryTemplate retry = RetryTemplate.builder().maxAttempts(1).noBackoff().build();
    private final OpenAiAudioProvider provider = new OpenAiAudioProvider(
            new OpenAiAudioTranscriptionModel(api, OpenAiAudioTranscriptionOptions.builder().model("stt-fixture").responseFormat(OpenAiAudioApi.TranscriptResponseFormat.TEXT).build(), retry),
            new OpenAiAudioSpeechModel(api, OpenAiAudioSpeechOptions.builder().model("tts-fixture").voice("alloy").responseFormat(OpenAiAudioApi.SpeechRequest.AudioResponseFormat.MP3).build(), retry));
    @Test void sendsMultipartWithControlledFilenameAndReturnsEditableText() {
        server.expect(requestTo("https://audio-test.invalid/v1/audio/transcriptions")).andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("filename=\"recording.wav\"")))
                .andRespond(withSuccess("editable transcript", MediaType.TEXT_PLAIN));
        assertThat(provider.transcribe(AudioFixtures.wav(16000))).isEqualTo("editable transcript"); server.verify();
    }
    @Test void requestsMp3ForServerControlledText() {
        server.expect(requestTo("https://audio-test.invalid/v1/audio/speech")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"model\":\"tts-fixture\",\"input\":\"controlled reply\",\"voice\":\"alloy\",\"response_format\":\"mp3\"}"))
                .andRespond(withSuccess(AudioFixtures.mp3(), MediaType.parseMediaType("audio/mpeg")));
        assertThat(provider.speak("controlled reply")).isEqualTo(AudioFixtures.mp3()); server.verify();
    }
    @Test void errorBodiesAreSanitizedAndNotRetried() {
        server.expect(requestTo("https://audio-test.invalid/v1/audio/transcriptions")).andRespond(withServerError().body("private-audio-marker"));
        assertThatThrownBy(() -> provider.transcribe(AudioFixtures.wav(16000))).isInstanceOf(AssistantFailure.class).hasMessageNotContaining("private-audio-marker");
        server.verify();
    }
    @Test void oversizedExternalResponseIsStoppedBeforeSdkBuffering() {
        server.expect(requestTo("https://audio-test.invalid/v1/audio/speech"))
                .andRespond(withSuccess(new byte[AudioFormats.MAX_BYTES + 1], MediaType.APPLICATION_OCTET_STREAM));
        assertThatThrownBy(() -> provider.speak("reply")).isInstanceOfSatisfying(AssistantFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE)); server.verify();
    }
}
