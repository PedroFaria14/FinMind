package com.lumora.infrastructure.assistant;

import java.time.Clock;
import java.util.UUID;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.infrastructure.security.FixedWindowRateLimiter;
import org.springframework.stereotype.Component;

@Component
public class AssistantThrottle {
    private final FixedWindowRateLimiter limiter;
    public AssistantThrottle(AssistantSettings settings, Clock clock) {
        limiter = new FixedWindowRateLimiter(settings.requestsPerMinute(), 60, 10000, clock);
    }
    public void check(UUID owner) {
        long retry = limiter.acquire(owner.toString()); if (retry > 0) throw AssistantFailure.limited(retry);
    }
}
