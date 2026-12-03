package com.lumora.infrastructure.audio;

import java.time.*;
import com.lumora.adapters.out.ai.*;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.audio.AudioService;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.AssistantCommand.Mode;
import com.lumora.infrastructure.assistant.*;
import org.springframework.ai.openai.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AudioSettings.class)
public class AudioConfiguration {
    @Bean(destroyMethod = "close")
    MemorySpeechSources speechSources(Clock clock) { return new MemorySpeechSources(clock); }
    @Bean(destroyMethod = "close")
    BoundedAudioProvider audioProvider(AssistantSettings assistant, AudioSettings settings, GeminiSettings gemini) {
        AudioProvider delegate = assistant.mode() == Mode.MOCK ? new MockAudioProvider()
                : assistant.mode() == Mode.GEMINI ? new GeminiAudioProvider(new GeminiHttpClient(gemini.apiKey(), Duration.ofMillis(settings.timeoutMillis())), gemini)
                : openAi(assistant, settings);
        return new BoundedAudioProvider(delegate, settings.concurrency(), settings.timeoutMillis());
    }
    private AudioProvider openAi(AssistantSettings assistant, AudioSettings settings) {
        if (!present(assistant.apiKey())) return new OpenAiAudioProvider(null, null);
        var transport = ProviderHttpTransport.audio(Duration.ofMillis(settings.timeoutMillis()));
        var transcription = present(settings.transcriptionModel()) ? OpenAiAudioTranscriptionModel.builder()
                .options(OpenAiAudioTranscriptionOptions.builder().apiKey(assistant.apiKey()).model(settings.transcriptionModel())
                        .maxRetries(0).timeout(Duration.ofMillis(settings.timeoutMillis()))
                        .responseFormat(com.openai.models.audio.AudioResponseFormat.TEXT).build()).httpClientBuilderCustomizer(transport).build() : null;
        var speech = present(settings.speechModel()) && present(settings.voice()) ? OpenAiAudioSpeechModel.builder()
                .options(OpenAiAudioSpeechOptions.builder().apiKey(assistant.apiKey()).model(settings.speechModel()).voice(settings.voice())
                        .maxRetries(0).timeout(Duration.ofMillis(settings.timeoutMillis()))
                        .responseFormat(OpenAiAudioSpeechOptions.AudioResponseFormat.MP3).speed(1.0).build()).httpClientBuilderCustomizer(transport).build() : null;
        return new OpenAiAudioProvider(transcription, speech);
    }
    private static boolean present(String value) { return value != null && !value.isBlank(); }
    @Bean
    AudioService audioService(AudioProvider provider, SpeechSources sources, AssistantService assistant, Clock clock, AssistantSettings settings) {
        return new AudioService(provider, sources, assistant, clock, settings.mode());
    }
}
