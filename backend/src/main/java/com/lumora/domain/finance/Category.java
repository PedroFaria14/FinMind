package com.lumora.domain.finance;

import java.time.Instant;
import java.util.UUID;

public record Category(UUID id, UUID owner, String name, TransactionType type, Instant createdAt) {
    @Override public String toString() { return "Category[redacted]"; }
}
