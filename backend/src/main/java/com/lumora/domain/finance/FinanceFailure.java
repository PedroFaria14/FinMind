package com.lumora.domain.finance;

/** Rule failures contain identifiers only, never user text, amounts or SQL diagnostics. */
public final class FinanceFailure extends RuntimeException {
    public enum Reason {
        WALLET_NOT_FOUND, CATEGORY_NOT_FOUND, TRANSACTION_NOT_FOUND,
        INSUFFICIENT_FUNDS, BALANCE_LIMIT, IDEMPOTENCY_CONFLICT, INVALID_INPUT
    }
    public enum Rule { AMOUNT, NAME, DESCRIPTION, CATEGORY_TYPE, PERIOD, PAGINATION, KEY, DATE, ID }

    private final Reason reason;
    private final String field;
    private final Rule rule;

    public FinanceFailure(Reason reason) { this(reason, null, null); }

    private FinanceFailure(Reason reason, String field, Rule rule) {
        super(reason.name());
        this.reason = reason;
        this.field = field;
        this.rule = rule;
    }

    public static FinanceFailure invalid(String field, Rule rule) {
        return new FinanceFailure(Reason.INVALID_INPUT, field, rule);
    }

    public Reason reason() { return reason; }
    public String field() { return field; }
    public Rule rule() { return rule; }
}
