package com.lumora.application.finance;

import java.time.Instant;
import java.util.UUID;
import com.lumora.domain.finance.FinanceFailure;
import com.lumora.domain.finance.TransactionType;

public record StatementFilter(UUID walletId, UUID categoryId, TransactionType type, Instant from, Instant to) {
    public StatementFilter {
        if (from != null && to != null && !to.isAfter(from)) {
            throw FinanceFailure.invalid("to", FinanceFailure.Rule.PERIOD);
        }
    }
}
