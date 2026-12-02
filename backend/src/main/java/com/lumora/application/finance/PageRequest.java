package com.lumora.application.finance;

import com.lumora.domain.finance.FinanceFailure;

public record PageRequest(int page, int size) {
    public PageRequest {
        if (page < 0 || page > 1_000_000) throw FinanceFailure.invalid("page", FinanceFailure.Rule.PAGINATION);
        if (size < 1 || size > 100) throw FinanceFailure.invalid("size", FinanceFailure.Rule.PAGINATION);
    }
    public long offset() { return (long) page * size; }
}
