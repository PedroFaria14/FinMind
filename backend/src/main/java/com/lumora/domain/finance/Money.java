package com.lumora.domain.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/** Exact nonnegative BRL value, bounded by NUMERIC(19,2); never rounds submitted amounts. */
public record Money(BigDecimal value) {
    public static final BigDecimal MAX = new BigDecimal("99999999999999999.99");
    private static final Pattern INPUT = Pattern.compile("(0|[1-9][0-9]{0,16})(\\.[0-9]{1,2})?");

    public Money {
        if (value == null || value.scale() > 2 || value.signum() < 0 || value.compareTo(MAX) > 0) {
            throw FinanceFailure.invalid("amount", FinanceFailure.Rule.AMOUNT);
        }
        value = value.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static Money zero() { return new Money(BigDecimal.ZERO); }

    public static Money positive(String input) {
        if (input == null || input.length() > 20 || !INPUT.matcher(input).matches()) {
            throw FinanceFailure.invalid("amount", FinanceFailure.Rule.AMOUNT);
        }
        var result = new Money(new BigDecimal(input));
        if (result.value.signum() == 0) throw FinanceFailure.invalid("amount", FinanceFailure.Rule.AMOUNT);
        return result;
    }

    public Money apply(TransactionType type, Money amount) {
        BigDecimal result = type == TransactionType.INCOME ? value.add(amount.value) : value.subtract(amount.value);
        if (result.signum() < 0) throw new FinanceFailure(FinanceFailure.Reason.INSUFFICIENT_FUNDS);
        if (result.compareTo(MAX) > 0) throw new FinanceFailure(FinanceFailure.Reason.BALANCE_LIMIT);
        return new Money(result);
    }

    public String decimal() { return value.toPlainString(); }
    @Override public String toString() { return "Money[redacted]"; }
}
