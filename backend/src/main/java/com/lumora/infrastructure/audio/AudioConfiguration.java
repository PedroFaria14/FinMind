package com.lumora.infrastructure.audio;

import java.net.http.HttpClient;
import java.time.*;
import com.lumora.adapters.out.ai.*;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.audio.AudioService;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.AssistantCommand.Mode;
import com.lumora.infrastructure.assistant.*;
import org.springframework.ai.openai.*;
import org.springframework.ai.openai.api.OpenAiAudioApi;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AudioSettings.class)
public class AudioConfiguration {
    @Bean(destroyMethod = "close")
    MemorySpeechSources speechSources(Clock clock) { return new MemorySpeechSources(clock); }
    @Bean(destroyMethod = "close")
    BoundedAudioProvider audioProvider(AssistantSettings assistant, AudioSettings settings) {
        AudioProvider delegate = assistant.mode() == Mode.MOCK ? new MockAudioProvider() : openAi(assistant, settings);
        return new BoundedAudioProvider(delegate, settings.concurrency(), settings.timeoutMillis());
    }
    private AudioProvider openAi(AssistantSettings assistant, AudioSettings settings) {
        if (!present(assistant.apiKey())) return new OpenAiAudioProvider(null, null);
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofMillis(settings.timeoutMillis()));
        var api = OpenAiAudioApi.builder().apiKey(assistant.apiKey())
                .restClientBuilder(RestClient.builder().requestFactory(factory).requestInterceptor(new AudioResponseLimit()))
                .responseErrorHandler(new ProviderErrorHandler()).build();
        var retry = RetryTemplate.builder().maxAttempts(1).noBackoff().build();
        var transcription = present(settings.transcriptionModel()) ? new OpenAiAudioTranscriptionModel(api,
                OpenAiAudioTranscriptionOptions.builder().model(settings.transcriptionModel())
                        .responseFormat(OpenAiAudioApi.TranscriptResponseFormat.TEXT).build(), retry) : null;
        var speech = present(settings.speechModel()) && present(settings.voice()) ? new OpenAiAudioSpeechModel(api,
                OpenAiAudioSpeechOptions.builder().model(settings.speechModel()).voice(settings.voice())
                        .responseFormat(OpenAiAudioApi.SpeechRequest.AudioResponseFormat.MP3).speed(1.0).build(), retry) : null;
        return new OpenAiAudioProvider(transcription, speech);
    }
    private static boolean present(String value) { return value != null && !value.isBlank(); }
    @Bean
    AudioService audioService(AudioProvider provider, SpeechSources sources, AssistantService assistant, Clock clock, AssistantSettings settings) {
        return new AudioService(provider, sources, assistant, clock, settings.mode());
    }
}
