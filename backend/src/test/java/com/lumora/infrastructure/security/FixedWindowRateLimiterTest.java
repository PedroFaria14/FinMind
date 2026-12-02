package com.lumora.infrastructure.security;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class FixedWindowRateLimiterTest {
    @Test
    void blocksAtLimitAndReopensOnlyAfterWindowExpires() {
        var clock = new MutableClock();
        var limiter = new FixedWindowRateLimiter(2, 60, 10, clock);
        assertThat(limiter.acquire("client")).isZero();
        assertThat(limiter.acquire("client")).isZero();
        assertThat(limiter.acquire("client")).isEqualTo(60);
        clock.time.set(59_001);
        assertThat(limiter.acquire("client")).isEqualTo(1);
        clock.time.set(60_000);
        assertThat(limiter.acquire("client")).isZero();
    }

    @Test
    void failsClosedAtCapacityWithoutEvictingActiveClients() {
        var clock = new MutableClock();
        var limiter = new FixedWindowRateLimiter(1, 60, 1, clock);
        assertThat(limiter.acquire("first")).isZero();
        assertThat(limiter.acquire("new-client")).isPositive();
        assertThat(limiter.acquire("first")).isPositive();
        clock.time.set(60_000);
        assertThat(limiter.acquire("new-client")).isZero();
    }

    @Test
    void concurrentRequestsCannotExceedLimit() throws Exception {
        var limiter = new FixedWindowRateLimiter(3, 60, 10, new MutableClock());
        try (var executor = Executors.newFixedThreadPool(8)) {
            var tasks = IntStream.range(0, 24).mapToObj(index ->
                    (Callable<Long>) () -> limiter.acquire("same-client")).toList();
            long allowed = 0;
            for (var result : executor.invokeAll(tasks)) if (result.get() == 0) allowed++;
            assertThat(allowed).isEqualTo(3);
        }
    }

    private static final class MutableClock extends Clock {
        private final AtomicLong time = new AtomicLong();
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(time.get()); }
    }
}
