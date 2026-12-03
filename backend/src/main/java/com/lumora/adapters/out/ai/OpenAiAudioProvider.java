package com.lumora.adapters.out.ai;

import com.lumora.application.port.out.AudioProvider;
import com.lumora.domain.assistant.AssistantFailure;
import org.springframework.ai.openai.OpenAiAudioSpeechModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionModel;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.client.RestClientException;

/** Audio configuration is independent of chat; absent models disable only their capability. */
public final class OpenAiAudioProvider implements AudioProvider {
    private final OpenAiAudioTranscriptionModel transcription;
    private final OpenAiAudioSpeechModel speech;
    public OpenAiAudioProvider(OpenAiAudioTranscriptionModel transcription, OpenAiAudioSpeechModel speech) {
        this.transcription = transcription; this.speech = speech;
    }
    @Override public boolean transcriptionAvailable() { return transcription != null; }
    @Override public boolean speechAvailable() { return speech != null; }
    @Override public String transcribe(byte[] wav) {
        if (!transcriptionAvailable()) throw unavailable();
        try {
            return transcription.call(new org.springframework.ai.audio.transcription.AudioTranscriptionPrompt(new ByteArrayResource(wav) {
                @Override public String getFilename() { return "recording.wav"; }
            })).getResult().getOutput();
        } catch (RuntimeException exception) { throw sanitized(exception); }
    }
    @Override public byte[] speak(String controlledText) {
        if (!speechAvailable()) throw unavailable();
        try { return speech.call(controlledText); }
        catch (RuntimeException exception) { throw sanitized(exception); }
    }
    private static AssistantFailure sanitized(RuntimeException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) if (cause instanceof AssistantFailure failure) return failure;
        return new AssistantFailure(exception instanceof com.openai.errors.OpenAIInvalidDataException ? AssistantFailure.Reason.INVALID_RESPONSE : AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
    }
    private static AssistantFailure unavailable() { return new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE); }
}
