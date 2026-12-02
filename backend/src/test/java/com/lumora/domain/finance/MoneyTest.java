package com.lumora.domain.finance;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class MoneyTest {
    @Test
    void performsExactDecimalArithmeticAndNormalizesScale() {
        var balance = Money.zero().apply(TransactionType.INCOME, Money.positive("0.1"))
                .apply(TransactionType.INCOME, Money.positive("0.20"));
        assertThat(balance.decimal()).isEqualTo("0.30");
        assertThat(balance.apply(TransactionType.EXPENSE, Money.positive("0.3")).decimal()).isEqualTo("0.00");
    }

    @Test
    void rejectsInvalidOrRoundedAmounts() {
        for (String value : new String[]{"0", "0.00", "-1", "1.001", "1e3", "01.00", "+2", "1,20", " 2", "100000000000000000.00"}) {
            assertThatThrownBy(() -> Money.positive(value)).isInstanceOf(FinanceFailure.class);
        }
        assertThatThrownBy(() -> new Money(new BigDecimal("1.000"))).isInstanceOf(FinanceFailure.class);
    }

    @Test
    void detectsInsufficientFundsAndNumericCapacityBeforeWriting() {
        assertThatThrownBy(() -> Money.zero().apply(TransactionType.EXPENSE, Money.positive("0.01")))
                .isInstanceOfSatisfying(FinanceFailure.class, failure ->
                        assertThat(failure.reason()).isEqualTo(FinanceFailure.Reason.INSUFFICIENT_FUNDS));
        assertThatThrownBy(() -> new Money(Money.MAX).apply(TransactionType.INCOME, Money.positive("0.01")))
                .isInstanceOfSatisfying(FinanceFailure.class, failure ->
                        assertThat(failure.reason()).isEqualTo(FinanceFailure.Reason.BALANCE_LIMIT));
    }
}
