package com.lumora.infrastructure.security;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/** Single-process bounded limiter. Active clients are never evicted to admit new keys. */
public final class FixedWindowRateLimiter {
    private final Map<String, Window> windows = new HashMap<>();
    private final int limit;
    private final long windowMillis;
    private final int capacity;
    private final Clock clock;

    public FixedWindowRateLimiter(int limit, int seconds, int capacity, Clock clock) {
        if (limit < 1 || seconds < 1 || capacity < 1) throw new IllegalArgumentException("Invalid limiter configuration");
        this.limit = limit;
        this.windowMillis = seconds * 1000L;
        this.capacity = capacity;
        this.clock = clock;
    }

    /** Returns zero when allowed, otherwise the positive Retry-After interval in seconds. */
    public synchronized long acquire(String key) {
        long now = clock.millis();
        var window = windows.get(key);
        if (window != null && window.endsAt > now) {
            if (window.attempts >= limit) return retryAfter(window.endsAt, now);
            window.attempts++;
            return 0;
        }
        if (window == null && windows.size() >= capacity) {
            windows.values().removeIf(value -> value.endsAt <= now);
            if (windows.size() >= capacity) {
                long earliest = windows.values().stream().mapToLong(value -> value.endsAt).min().orElse(now + 1000);
                return retryAfter(earliest, now);
            }
        }
        windows.put(key, new Window(now + windowMillis));
        return 0;
    }

    private static long retryAfter(long end, long now) {
        return Math.max(1, (end - now + 999) / 1000);
    }

    private static final class Window {
        private final long endsAt;
        private int attempts = 1;
        private Window(long endsAt) { this.endsAt = endsAt; }
    }
}
