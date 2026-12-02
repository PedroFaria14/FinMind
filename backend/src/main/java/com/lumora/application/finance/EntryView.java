package com.lumora.application.finance;

import com.lumora.domain.finance.LedgerEntry;

/** Read projection; labels are fetched with a join instead of per-entry repository calls. */
public record EntryView(LedgerEntry entry, String walletName, String categoryName) {
    @Override public String toString() { return "EntryView[redacted]"; }
}
