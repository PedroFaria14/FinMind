package com.lumora.application.finance;

import java.math.BigDecimal;
import java.time.Instant;

/** An aggregate may exceed a single wallet's capacity; it is not a Money balance. */
public record ExpenseSummary(BigDecimal total, long count, Instant from, Instant to) {
    public ExpenseSummary { total = total.setScale(2); }
    @Override public String toString() { return "ExpenseSummary[redacted]"; }
}
