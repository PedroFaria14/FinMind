package com.lumora.infrastructure.audio;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import com.lumora.application.port.out.SpeechSources;
import com.lumora.domain.assistant.AssistantCommand.Status;

/** Short-lived controlled text only; never caches uploaded/generated audio or client prompts. */
public final class MemorySpeechSources implements SpeechSources, AutoCloseable {
    private record Key(UUID owner, UUID command) {}
    private final LinkedHashMap<Key, Source> entries = new LinkedHashMap<>();
    private final Clock clock;
    private final ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("speech-expiry").factory());
    public MemorySpeechSources(Clock clock) {
        this.clock = clock; cleaner.scheduleWithFixedDelay(this::clean, 30, 30, TimeUnit.SECONDS);
    }
    @Override public synchronized void put(UUID owner, UUID command, Status status, String text) {
        if (text == null || text.isBlank() || text.length() > 1200 || status == Status.EXPIRED) return;
        clean(); var key = new Key(owner, command); var old = entries.get(key);
        if (old != null && rank(old.status()) > rank(status)) return;
        entries.remove(key);
        long owned = entries.keySet().stream().filter(value -> value.owner().equals(owner)).count();
        if (owned >= 20) {
            var first = entries.keySet().stream().filter(value -> value.owner().equals(owner)).findFirst().orElseThrow(); entries.remove(first);
        }
        while (entries.size() >= 256) entries.remove(entries.keySet().iterator().next());
        entries.put(key, new Source(status, text, clock.instant().plusSeconds(300)));
    }
    @Override public synchronized Optional<Source> find(UUID owner, UUID command, Status status) {
        var key = new Key(owner, command); var value = entries.get(key);
        if (value != null && !value.expiresAt().isAfter(clock.instant())) { entries.remove(key); return Optional.empty(); }
        return value != null && value.status() == status ? Optional.of(value) : Optional.empty();
    }
    private synchronized void clean() { entries.values().removeIf(value -> !value.expiresAt().isAfter(clock.instant())); }
    private static int rank(Status status) { return status == Status.CONFIRMED ? 2 : status == Status.PENDING ? 1 : 0; }
    @Override public synchronized void close() { cleaner.shutdownNow(); entries.clear(); }
}
