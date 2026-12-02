package com.lumora.domain.finance;

import java.time.Instant;
import java.util.UUID;

/** Immutable posted entry. Corrections and transfers are deliberately not part of this phase. */
public record LedgerEntry(UUID id, UUID owner, UUID walletId, UUID categoryId, TransactionType type,
                          Money amount, Instant occurredAt, String description, Instant createdAt) {
    public boolean samePayload(UUID wallet, UUID category, TransactionType kind, Money value,
                               Instant occurrence, String text) {
        return walletId.equals(wallet) && categoryId.equals(category) && type == kind
                && amount.equals(value) && occurredAt.equals(occurrence) && description.equals(text);
    }
    @Override public String toString() { return "LedgerEntry[redacted]"; }
}
