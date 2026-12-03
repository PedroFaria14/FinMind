package com.lumora.application.audio;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.*;
import com.lumora.domain.audio.*;

public final class AudioService {
    private final AudioProvider provider;
    private final SpeechSources sources;
    private final AssistantService assistant;
    private final Clock clock;
    private final AssistantCommand.Mode mode;
    public AudioService(AudioProvider provider, SpeechSources sources, AssistantService assistant, Clock clock, AssistantCommand.Mode mode) {
        this.provider = provider; this.sources = sources; this.assistant = assistant; this.clock = clock; this.mode = mode;
    }
    public AssistantCommand.Mode mode() { return mode; }
    public boolean transcriptionAvailable() { return provider.transcriptionAvailable(); }
    public boolean speechAvailable() { return provider.speechAvailable(); }
    public String speechContentType() { return mode == AssistantCommand.Mode.GEMINI ? "audio/wav" : "audio/mpeg"; }
    public record Transcript(String transcript, AssistantCommand.Mode mode, boolean simulated) {
        @Override public String toString() { return "Transcript[redacted]"; }
    }
    public Transcript transcribe(byte[] wav, boolean consent) {
        consent(consent); AudioFormats.wav(wav);
        if (!provider.transcriptionAvailable()) throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
        String text = provider.transcribe(wav);
        if (text == null || text.isBlank() || text.length() > 2000 || text.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            throw new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE);
        }
        return new Transcript(text.strip(), mode, mode == AssistantCommand.Mode.MOCK);
    }
    public byte[] speak(UUID owner, UUID commandId, boolean consent) {
        consent(consent);
        AssistantCommand command;
        try { command = assistant.command(owner, commandId); }
        catch (AssistantFailure failure) {
            if (failure.reason() == AssistantFailure.Reason.NOT_FOUND) throw new AudioFailure(AudioFailure.Reason.SPEECH_NOT_FOUND);
            throw failure;
        }
        if (command.mode() != mode) throw new AudioFailure(AudioFailure.Reason.SPEECH_NOT_FOUND);
        var source = sources.find(owner, commandId, command.effectiveStatus(clock.instant()))
                .orElseThrow(() -> new AudioFailure(AudioFailure.Reason.SPEECH_NOT_FOUND));
        if (!provider.speechAvailable()) throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
        byte[] result = provider.speak(source.text());
        try { if (mode == AssistantCommand.Mode.GEMINI) AudioFormats.speechWav(result); else AudioFormats.mp3(result); }
        catch (IllegalArgumentException exception) { throw new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE); }
        // A provider call is outside DB transactions; discard an obsolete pending reply if confirmation won the race.
        if (assistant.command(owner, commandId).effectiveStatus(clock.instant()) != source.status()) {
            throw new AudioFailure(AudioFailure.Reason.SPEECH_NOT_FOUND);
        }
        return result;
    }
    private void consent(boolean value) {
        if (mode != AssistantCommand.Mode.MOCK && !value) throw AssistantFailure.invalid("providerConsent", "audio-consent");
    }
}
