package com.lumora.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import com.lumora.domain.assistant.AssistantCommand.Status;

public interface SpeechSources {
    void put(UUID owner, UUID command, Status status, String text);
    Optional<Source> find(UUID owner, UUID command, Status status);
    record Source(Status status, String text, Instant expiresAt) {
        @Override public String toString() { return "SpeechSource[redacted]"; }
    }
}
