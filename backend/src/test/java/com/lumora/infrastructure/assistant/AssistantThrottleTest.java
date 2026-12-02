package com.lumora.infrastructure.assistant;

import java.time.Clock;
import java.util.UUID;
import com.lumora.domain.assistant.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AssistantThrottleTest {
    @Test
    void quotasAreBoundedPerTrustedUserRatherThanModelArguments() {
        var settings = new AssistantSettings(AssistantCommand.Mode.MOCK, "", "", 1, 1, 1000);
        var throttle = new AssistantThrottle(settings, Clock.systemUTC()); var owner = UUID.randomUUID();
        throttle.check(owner);
        assertThatThrownBy(() -> throttle.check(owner)).isInstanceOfSatisfying(AssistantFailure.class,
                failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.RATE_LIMITED));
        assertThatCode(() -> throttle.check(UUID.randomUUID())).doesNotThrowAnyException();
    }
}
