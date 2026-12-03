package com.lumora.application.audio;

import java.time.*;
import java.util.*;
import com.lumora.AudioFixtures;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.*;
import com.lumora.domain.audio.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AudioServiceTest {
    private final AudioProvider provider = mock(AudioProvider.class);
    private final SpeechSources sources = mock(SpeechSources.class);
    private final AssistantService assistant = mock(AssistantService.class);
    private final UUID owner = UUID.randomUUID(), id = UUID.randomUUID();
    private final Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
    private AudioService service(AssistantCommand.Mode mode) { return new AudioService(provider, sources, assistant, clock, mode); }
    @Test void externalConsentIsRequiredBeforeEitherProviderOperation() {
        for (var mode : new AssistantCommand.Mode[] {AssistantCommand.Mode.OPENAI, AssistantCommand.Mode.GEMINI}) {
            var service = service(mode);
            for (Runnable operation : List.<Runnable>of(() -> service.transcribe(AudioFixtures.wav(16000), false), () -> service.speak(owner, id, false))) {
                assertThatThrownBy(operation::run).isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.field()).isEqualTo("providerConsent"));
            }
        }
        verifyNoInteractions(provider, sources, assistant);
    }
    @Test void invalidUploadsNeverReachProviderAndMissingModelIsUnavailable() {
        var service = service(AssistantCommand.Mode.MOCK);
        assertThatThrownBy(() -> service.transcribe(new byte[0], false)).isInstanceOf(AudioFailure.class);
        verifyNoInteractions(provider);
        assertThatThrownBy(() -> service.transcribe(AudioFixtures.wav(16000), false)).isInstanceOfSatisfying(AssistantFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.PROVIDER_UNAVAILABLE));
        verify(provider, never()).transcribe(any());
    }
    @Test void transcriptIsEditableBoundedAndExplicitlySimulatedWithoutChat() {
        when(provider.transcriptionAvailable()).thenReturn(true); when(provider.transcribe(any())).thenReturn("  editable text  ");
        var result = service(AssistantCommand.Mode.MOCK).transcribe(AudioFixtures.wav(16000), false);
        assertThat(result.transcript()).isEqualTo("editable text"); assertThat(result.simulated()).isTrue();
        verifyNoInteractions(assistant, sources);
        for (String text : new String[]{null, " ", "x".repeat(2001), "a\0b", "\ud800"}) {
            when(provider.transcribe(any())).thenReturn(text);
            assertThatThrownBy(() -> service(AssistantCommand.Mode.MOCK).transcribe(AudioFixtures.wav(16000), false))
                    .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE));
        }
    }
    @Test void foreignAndAbsentCommandsAreIndistinguishableAndDoNotCallSpeechProvider() {
        when(assistant.command(owner, id)).thenThrow(new AssistantFailure(AssistantFailure.Reason.NOT_FOUND));
        assertThatThrownBy(() -> service(AssistantCommand.Mode.MOCK).speak(owner, id, false)).isInstanceOfSatisfying(AudioFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AudioFailure.Reason.SPEECH_NOT_FOUND));
        verifyNoInteractions(provider, sources);
    }
    @Test void aCommandFromAnotherProviderCannotReuseConsentForTheCurrentProvider() {
        when(assistant.command(owner, id)).thenReturn(command(AssistantCommand.Status.ANSWERED));
        assertThatThrownBy(() -> service(AssistantCommand.Mode.GEMINI).speak(owner, id, true)).isInstanceOfSatisfying(AudioFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AudioFailure.Reason.SPEECH_NOT_FOUND));
        verifyNoInteractions(provider, sources);
    }
    @Test void onlyServerSourceIsSpokenAndMalformedMp3IsRejectedWithoutConfirmation() {
        var command = command(AssistantCommand.Status.CONFIRMED);
        when(assistant.command(owner, id)).thenReturn(command); when(provider.speechAvailable()).thenReturn(true);
        when(sources.find(owner, id, AssistantCommand.Status.CONFIRMED)).thenReturn(Optional.of(new SpeechSources.Source(command.status(), "server template", Instant.EPOCH.plusSeconds(300))));
        when(provider.speak("server template")).thenReturn(AudioFixtures.mp3());
        assertThat(service(AssistantCommand.Mode.MOCK).speak(owner, id, false)).isEqualTo(AudioFixtures.mp3());
        when(provider.speak(anyString())).thenReturn("not an mp3".getBytes());
        assertThatThrownBy(() -> service(AssistantCommand.Mode.MOCK).speak(owner, id, false)).isInstanceOfSatisfying(AssistantFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE));
        verify(assistant, never()).confirm(any(), any(), any());
    }
    @Test void discardsSpeechIfPendingProposalIsConfirmedWhileProviderRuns() {
        when(assistant.command(owner, id)).thenReturn(command(AssistantCommand.Status.PENDING), command(AssistantCommand.Status.CONFIRMED));
        when(sources.find(owner, id, AssistantCommand.Status.PENDING)).thenReturn(Optional.of(new SpeechSources.Source(AssistantCommand.Status.PENDING, "pending", Instant.EPOCH.plusSeconds(300))));
        when(provider.speechAvailable()).thenReturn(true); when(provider.speak("pending")).thenReturn(AudioFixtures.mp3());
        assertThatThrownBy(() -> service(AssistantCommand.Mode.MOCK).speak(owner, id, false)).isInstanceOf(AudioFailure.class);
    }
    private AssistantCommand command(AssistantCommand.Status status) {
        return new AssistantCommand(id, owner, AssistantIntent.Action.CLARIFY, status, AssistantCommand.Mode.MOCK, "UTC", "assistant.clarify", Instant.EPOCH, Instant.EPOCH.plusSeconds(600), null, null);
    }
}
