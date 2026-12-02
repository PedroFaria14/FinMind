package com.lumora.domain.finance;

import java.time.Instant;
import java.util.UUID;

public record Wallet(UUID id, UUID owner, String name, Money balance, Instant createdAt) {
    public Wallet apply(TransactionType type, Money amount) {
        return new Wallet(id, owner, name, balance.apply(type, amount), createdAt);
    }
    @Override public String toString() { return "Wallet[redacted]"; }
}
