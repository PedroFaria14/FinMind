package com.lumora.infrastructure.audio;

import java.time.Clock;
import java.util.UUID;
import com.lumora.domain.assistant.AssistantFailure;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AudioThrottleTest {
    @Test void quotasAreSeparatePerOperationAndOwner() {
        var throttle = new AudioThrottle(new AudioSettings("", "", "", 1, 1, 1000), Clock.systemUTC()); var owner = UUID.randomUUID();
        throttle.transcription(owner); throttle.speech(owner);
        assertThatThrownBy(() -> throttle.transcription(owner)).isInstanceOf(AssistantFailure.class);
        assertThatThrownBy(() -> throttle.speech(owner)).isInstanceOf(AssistantFailure.class);
        assertThatCode(() -> throttle.transcription(UUID.randomUUID())).doesNotThrowAnyException();
    }
}
