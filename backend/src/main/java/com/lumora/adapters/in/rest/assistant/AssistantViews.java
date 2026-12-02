package com.lumora.adapters.in.rest.assistant;

import java.time.*;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.finance.PageResult;
import com.lumora.domain.assistant.*;
import com.lumora.domain.finance.TransactionType;
import static com.lumora.adapters.in.rest.finance.FinanceViews.*;
import static com.lumora.domain.assistant.AssistantCommand.*;

public final class AssistantViews {
    private AssistantViews() {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CommandView(UUID commandId, Status status, AssistantIntent.Action intent, Mode mode, String timeZone,
            String message, Instant createdAt, Instant expiresAt, UUID transactionId, ProposalView proposal, DataView data, boolean speechAvailable) {
        @Override public String toString() { return "CommandView[redacted]"; }
    }
    public record ProposalView(UUID walletId, String walletName, UUID categoryId, String categoryName, TransactionType type,
                               String amount, String currency, LocalDate referenceDate, Instant occurredAt) {
        static ProposalView from(Proposal value) {
            return value == null ? null : new ProposalView(value.walletId(), value.walletName(), value.categoryId(), value.categoryName(),
                    value.type(), value.amount().decimal(), "BRL", value.referenceDate(), value.occurredAt());
        }
        @Override public String toString() { return "ProposalView[redacted]"; }
    }
    public record SummaryView(String total, long count, String currency, Instant from, Instant to) {
        @Override public String toString() { return "SummaryView[redacted]"; }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DataView(WalletView balance, PageResult<TransactionView> transactions, SummaryView summary) {
        static DataView from(AssistantService.Data value) {
            if (value == null) return null;
            var summary = value.summary();
            return new DataView(value.balance() == null ? null : WalletView.from(value.balance()),
                    value.transactions() == null ? null : value.transactions().map(TransactionView::from),
                    summary == null ? null : new SummaryView(summary.total().toPlainString(), summary.count(), "BRL", summary.from(), summary.to()));
        }
        @Override public String toString() { return "AssistantDataView[redacted]"; }
    }
    public record AudioCapabilities(boolean transcriptionAvailable, boolean speechAvailable, boolean simulated) {}
    public record HistoryView(java.util.List<CommandView> items, PageResult.Pagination pagination, Mode mode, boolean providerConsentRequired, AudioCapabilities audio) {}
}
