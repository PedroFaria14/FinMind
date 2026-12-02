package com.lumora.infrastructure.audio;

import java.time.Clock;
import java.util.UUID;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.infrastructure.security.FixedWindowRateLimiter;
import org.springframework.stereotype.Component;

@Component
public class AudioThrottle {
    private final FixedWindowRateLimiter transcriptions;
    private final FixedWindowRateLimiter speech;
    public AudioThrottle(AudioSettings settings, Clock clock) {
        transcriptions = new FixedWindowRateLimiter(settings.requestsPerMinute(), 60, 10000, clock);
        speech = new FixedWindowRateLimiter(settings.requestsPerMinute(), 60, 10000, clock);
    }
    public void transcription(UUID owner) { check(transcriptions, owner); }
    public void speech(UUID owner) { check(speech, owner); }
    private void check(FixedWindowRateLimiter limiter, UUID owner) {
        long retry = limiter.acquire(owner.toString()); if (retry > 0) throw AssistantFailure.limited(retry);
    }
}
