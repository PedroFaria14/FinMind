package com.lumora.infrastructure.audio;

import java.time.*;
import java.util.*;
import com.lumora.domain.assistant.AssistantCommand.Status;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class MemorySpeechSourcesTest {
    private final UUID owner = UUID.randomUUID(), id = UUID.randomUUID();
    @Test void isolatesOwnerAndStatusWithoutExtendingExpiryOnReads() {
        try (var sources = new MemorySpeechSources(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))) {
            sources.put(owner, id, Status.PENDING, "pending");
            assertThat(sources.find(UUID.randomUUID(), id, Status.PENDING)).isEmpty();
            assertThat(sources.find(owner, id, Status.CONFIRMED)).isEmpty();
            assertThat(sources.find(owner, id, Status.PENDING)).get().satisfies(value -> assertThat(value.expiresAt()).isEqualTo(Instant.EPOCH.plusSeconds(300)));
        }
    }
    @Test void expiresAtTheExactTtlBoundary() {
        var clock = org.mockito.Mockito.mock(Clock.class);
        org.mockito.Mockito.when(clock.instant()).thenReturn(Instant.EPOCH);
        try (var sources = new MemorySpeechSources(clock)) {
            sources.put(owner, id, Status.ANSWERED, "reply");
            org.mockito.Mockito.when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(300));
            assertThat(sources.find(owner, id, Status.ANSWERED)).isEmpty();
        }
    }
    @Test void latePendingReplyCannotReplaceAConfirmedOne() {
        try (var sources = new MemorySpeechSources(Clock.systemUTC())) {
            sources.put(owner, id, Status.CONFIRMED, "confirmed"); sources.put(owner, id, Status.PENDING, "pending");
            assertThat(sources.find(owner, id, Status.PENDING)).isEmpty();
            assertThat(sources.find(owner, id, Status.CONFIRMED)).get().satisfies(value -> assertThat(value.text()).isEqualTo("confirmed"));
        }
    }
    @Test void evictsOldestPerUserAndGlobally() {
        try (var sources = new MemorySpeechSources(Clock.systemUTC())) {
            sources.put(owner, id, Status.ANSWERED, "first");
            for (int index = 0; index < 20; index++) sources.put(owner, UUID.randomUUID(), Status.ANSWERED, "reply");
            assertThat(sources.find(owner, id, Status.ANSWERED)).isEmpty();
            sources.put(owner, id, Status.ANSWERED, "first global");
            for (int index = 0; index < 256; index++) sources.put(UUID.randomUUID(), UUID.randomUUID(), Status.ANSWERED, "reply");
            assertThat(sources.find(owner, id, Status.ANSWERED)).isEmpty();
        }
    }
    @Test void ignoresExpiredAndOversizedSourcesAndClearsOnClose() {
        var sources = new MemorySpeechSources(Clock.systemUTC());
        try {
            sources.put(owner, id, Status.EXPIRED, "reply"); sources.put(owner, id, Status.ANSWERED, "x".repeat(1201));
            assertThat(sources.find(owner, id, Status.ANSWERED)).isEmpty();
            sources.put(owner, id, Status.ANSWERED, "reply"); sources.close();
            assertThat(sources.find(owner, id, Status.ANSWERED)).isEmpty();
        } finally { sources.close(); }
    }
}
