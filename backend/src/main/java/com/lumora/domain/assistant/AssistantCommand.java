package com.lumora.domain.assistant;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.lumora.domain.finance.Money;
import com.lumora.domain.finance.TransactionType;

public record AssistantCommand(UUID id, UUID owner, AssistantIntent.Action intent, Status status, Mode mode,
        String timeZone, String messageKey, Instant createdAt, Instant expiresAt, Proposal proposal, UUID transactionId) {
    public enum Status { ANSWERED, NEEDS_CLARIFICATION, PENDING, CONFIRMED, EXPIRED }
    public enum Mode { MOCK, OPENAI, GEMINI }
    public record Proposal(UUID walletId, String walletName, UUID categoryId, String categoryName,
                           TransactionType type, Money amount, LocalDate referenceDate, Instant occurredAt) {
        @Override public String toString() { return "Proposal[redacted]"; }
    }
    public Status effectiveStatus(Instant now) {
        return status == Status.PENDING && !expiresAt.isAfter(now) ? Status.EXPIRED : status;
    }
    public AssistantCommand confirmed(UUID entryId) {
        return new AssistantCommand(id, owner, intent, Status.CONFIRMED, mode, timeZone,
                "assistant.confirmed", createdAt, expiresAt, proposal, entryId);
    }
    @Override public String toString() { return "AssistantCommand[redacted]"; }
}
