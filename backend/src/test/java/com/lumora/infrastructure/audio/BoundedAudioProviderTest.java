package com.lumora.infrastructure.audio;

import java.util.concurrent.*;
import com.lumora.application.port.out.AudioProvider;
import com.lumora.domain.assistant.AssistantFailure;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BoundedAudioProviderTest {
    @Test void timesOutAndInterruptsTheWorker() throws Exception {
        var provider = mock(AudioProvider.class); var interrupted = new CountDownLatch(1);
        when(provider.transcribe(any())).thenAnswer(call -> {
            try { new CountDownLatch(1).await(); } catch (InterruptedException exception) { interrupted.countDown(); Thread.currentThread().interrupt(); }
            return "unused";
        });
        try (var bounded = new BoundedAudioProvider(provider, 1, 30)) {
            assertThatThrownBy(() -> bounded.transcribe(new byte[0])).isInstanceOfSatisfying(AssistantFailure.class,
                    failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.PROVIDER_UNAVAILABLE));
            assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
        }
    }
    @Test void hasNoQueueAndSharesAudioCapacityWithoutUsingChatWorkers() throws Exception {
        var provider = mock(AudioProvider.class); var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        when(provider.speak(anyString())).thenAnswer(call -> { entered.countDown(); release.await(); return new byte[0]; });
        try (var bounded = new BoundedAudioProvider(provider, 1, 5000); var client = Executors.newSingleThreadExecutor()) {
            var call = client.submit(() -> bounded.speak("first"));
            try {
                assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> bounded.transcribe(new byte[0])).isInstanceOfSatisfying(AssistantFailure.class,
                        failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.RATE_LIMITED));
            } finally { release.countDown(); }
            assertThat(call.get(2, TimeUnit.SECONDS)).isEmpty();
        }
    }
    @Test void absentAudioModelsDoNotPreventTextModeConfiguration() {
        var assistant = new com.lumora.infrastructure.assistant.AssistantSettings(com.lumora.domain.assistant.AssistantCommand.Mode.OPENAI, "local-stub-only", "chat-model", 10, 1, 1000);
        try (var audio = new AudioConfiguration().audioProvider(assistant, new AudioSettings("", "", "", 6, 1, 1000), null)) {
            assertThat(audio.transcriptionAvailable()).isFalse(); assertThat(audio.speechAvailable()).isFalse();
        }
    }
}
