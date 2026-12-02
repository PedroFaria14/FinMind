package com.lumora.domain.assistant;

import com.lumora.domain.finance.TransactionType;

/** Untrusted model interpretation: application validation remains mandatory. */
public record AssistantIntent(Action action, String amount, String categoryName, String date, Period period, TransactionType type) {
    public enum Action { BALANCE, TRANSACTIONS, SUMMARY, PROPOSE_INCOME, PROPOSE_EXPENSE, CLARIFY }
    public enum Period { TODAY, YESTERDAY, CURRENT_MONTH, PREVIOUS_MONTH, LAST_30_DAYS }
    public static AssistantIntent clarify() { return new AssistantIntent(Action.CLARIFY, null, null, null, null, null); }
    @Override public String toString() { return "AssistantIntent[redacted]"; }
}
