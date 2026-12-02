package com.lumora.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.lumora.application.finance.PageRequest;
import com.lumora.domain.assistant.AssistantCommand;

public interface AssistantStore {
    void insert(AssistantCommand command);
    Optional<AssistantCommand> find(UUID owner, UUID id);
    Optional<AssistantCommand> lock(UUID owner, UUID id);
    void confirm(AssistantCommand command, String correlationId, Instant confirmedAt);
    List<AssistantCommand> history(UUID owner, PageRequest page);
    long count(UUID owner);
}
