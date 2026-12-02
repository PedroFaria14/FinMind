package com.lumora.adapters.in.rest.finance;

import java.time.Instant;
import java.util.UUID;
import com.lumora.application.finance.EntryView;
import com.lumora.domain.finance.*;

public final class FinanceViews {
    private FinanceViews() {}
    public record WalletView(UUID id, String name, String balance, String currency, Instant createdAt) {
        public static WalletView from(Wallet value) {
            return new WalletView(value.id(), value.name(), value.balance().decimal(), "BRL", value.createdAt());
        }
        @Override public String toString() { return "WalletView[redacted]"; }
    }
    public record CategoryView(UUID id, String name, TransactionType type, Instant createdAt) {
        public static CategoryView from(Category value) { return new CategoryView(value.id(), value.name(), value.type(), value.createdAt()); }
        @Override public String toString() { return "CategoryView[redacted]"; }
    }
    public record TransactionView(UUID id, UUID walletId, String walletName, UUID categoryId, String categoryName,
            TransactionType type, String amount, String currency, Instant occurredAt, String description, Instant createdAt) {
        public static TransactionView from(EntryView value) {
            var entry = value.entry();
            return new TransactionView(entry.id(), entry.walletId(), value.walletName(), entry.categoryId(), value.categoryName(),
                    entry.type(), entry.amount().decimal(), "BRL", entry.occurredAt(), entry.description(), entry.createdAt());
        }
        @Override public String toString() { return "TransactionView[redacted]"; }
    }
}
