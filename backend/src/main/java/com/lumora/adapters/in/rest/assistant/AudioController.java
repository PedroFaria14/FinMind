package com.lumora.adapters.in.rest.assistant;

import java.io.IOException;
import java.util.UUID;
import com.lumora.application.audio.AudioService;
import com.lumora.application.auth.AuthService;
import com.lumora.domain.audio.*;
import com.lumora.infrastructure.audio.AudioThrottle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class AudioController {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(AudioController.class);
    private final AudioService audio;
    private final AuthService auth;
    private final AudioThrottle throttle;
    public AudioController(AudioService audio, AuthService auth, AudioThrottle throttle) {
        this.audio = audio; this.auth = auth; this.throttle = throttle;
    }
    @PostMapping(value = "/api/assistant/transcriptions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<AudioService.Transcript> transcribe(@AuthenticationPrincipal Jwt jwt, @RequestParam MultipartFile audio,
            @RequestParam(defaultValue = "false") boolean providerConsent) throws IOException {
        throttle.transcription(owner(jwt));
        if (audio.getSize() > AudioFormats.MAX_BYTES) throw new AudioFailure(AudioFailure.Reason.TOO_LARGE);
        byte[] bytes;
        try (var stream = audio.getInputStream()) { bytes = stream.readNBytes(AudioFormats.MAX_BYTES + 1); }
        var result = this.audio.transcribe(bytes, providerConsent);
        LOG.info("Assistant audio processed [operation=transcription, mode={}]", this.audio.mode());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
    @PostMapping(value = "/api/assistant/speech", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<byte[]> speak(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SpeechInput input) {
        UUID owner = owner(jwt); throttle.speech(owner);
        byte[] bytes = audio.speak(owner, input.commandId(), input.providerConsent());
        LOG.info("Assistant audio processed [operation=speech, mode={}]", audio.mode());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(audio.speechContentType())).cacheControl(CacheControl.noStore())
                .header("X-Assistant-Mode", audio.mode().name()).header("X-Audio-Simulated", Boolean.toString(audio.mode() == com.lumora.domain.assistant.AssistantCommand.Mode.MOCK))
                .body(bytes);
    }
    private UUID owner(Jwt jwt) { return auth.currentUser(UUID.fromString(jwt.getSubject())).id(); }
    public record SpeechInput(@NotNull UUID commandId, boolean providerConsent) {}
}
