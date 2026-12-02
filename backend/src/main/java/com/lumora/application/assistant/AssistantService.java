package com.lumora.application.assistant;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import com.lumora.application.finance.*;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.*;
import com.lumora.domain.finance.*;
import static com.lumora.domain.assistant.AssistantCommand.*;
import static com.lumora.domain.assistant.AssistantIntent.*;

public final class AssistantService {
    private final FinanceService finance;
    private final FinanceUnitOfWork unit;
    private final AssistantStore store;
    private final AssistantInterpreter interpreter;
    private final Clock clock;
    private final Mode mode;

    public AssistantService(FinanceService finance, FinanceUnitOfWork unit, AssistantStore store,
                            AssistantInterpreter interpreter, Clock clock, Mode mode) {
        this.finance = finance; this.unit = unit; this.store = store;
        this.interpreter = interpreter; this.clock = clock; this.mode = mode;
    }

    public Mode mode() { return mode; }
    public record Input(String message, String timeZone, UUID walletId, UUID categoryId, LocalDate referenceDate, boolean providerConsent) {
        @Override public String toString() { return "AssistantInput[redacted]"; }
    }
    public record Data(Wallet balance, PageResult<EntryView> transactions, ExpenseSummary summary) {
        @Override public String toString() { return "AssistantData[redacted]"; }
    }
    public record Result(AssistantCommand command, Data data) {}

    public Result chat(UUID owner, Input input) {
        validate(input);
        ZoneId zone = zone(input.timeZone());
        if (input.walletId() != null) finance.wallet(owner, input.walletId());
        if (input.categoryId() != null) finance.category(owner, input.categoryId());
        // External interpretation is deliberately outside every database transaction.
        AssistantIntent intent = AssistantEvidence.multipleActions(input.message()) || AssistantEvidence.unsupportedCurrency(input.message())
                ? AssistantIntent.clarify() : interpreter.interpret(input.message());
        if (intent == null || intent.action() == null) throw new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE);
        Result result = switch (intent.action()) {
            case BALANCE -> input.walletId() == null ? clarify(owner, input, intent.action(), "assistant.need-wallet")
                    : answered(owner, input, intent.action(), new Data(finance.wallet(owner, input.walletId()), null, null));
            case TRANSACTIONS, SUMMARY -> query(owner, input, zone, intent);
            case PROPOSE_INCOME, PROPOSE_EXPENSE -> propose(owner, input, zone, intent);
            case CLARIFY -> clarify(owner, input, intent.action(), "assistant.clarify");
        };
        unit.write(() -> { store.insert(result.command()); return result; });
        return result;
    }

    private Result query(UUID owner, Input input, ZoneId zone, AssistantIntent intent) {
        var today = clock.instant().atZone(zone).toLocalDate();
        AssistantIntent.Period period = intent.period() == null ? AssistantIntent.Period.CURRENT_MONTH : intent.period();
        LocalDate from = switch (period) {
            case TODAY -> today;
            case YESTERDAY -> today.minusDays(1);
            case CURRENT_MONTH -> today.withDayOfMonth(1);
            case PREVIOUS_MONTH -> today.withDayOfMonth(1).minusMonths(1);
            case LAST_30_DAYS -> today.minusDays(29);
        };
        LocalDate to = switch (period) {
            case CURRENT_MONTH -> today.withDayOfMonth(1).plusMonths(1);
            case PREVIOUS_MONTH -> today.withDayOfMonth(1);
            case YESTERDAY -> today;
            default -> today.plusDays(1);
        };
        if (intent.action() == Action.SUMMARY && input.categoryId() != null &&
                finance.category(owner, input.categoryId()).type() != TransactionType.EXPENSE) {
            return clarify(owner, input, intent.action(), "assistant.need-category");
        }
        var filter = new StatementFilter(input.walletId(), input.categoryId(),
                intent.action() == Action.SUMMARY ? TransactionType.EXPENSE : intent.type(), from.atStartOfDay(zone).toInstant(), to.atStartOfDay(zone).toInstant());
        return intent.action() == Action.SUMMARY
                ? answered(owner, input, intent.action(), new Data(null, null, finance.expenseSummary(owner, filter)))
                : answered(owner, input, intent.action(), new Data(null, finance.entries(owner, filter, new PageRequest(0, 20)), null));
    }

    private Result propose(UUID owner, Input input, ZoneId zone, AssistantIntent intent) {
        if (input.walletId() == null) return clarify(owner, input, intent.action(), "assistant.need-wallet");
        Money amount;
        try { amount = Money.positive(intent.amount()); }
        catch (FinanceFailure exception) { return clarify(owner, input, intent.action(), "assistant.need-amount"); }
        if (!AssistantEvidence.containsAmount(input.message(), amount)) return clarify(owner, input, intent.action(), "assistant.need-amount");
        TransactionType type = intent.action() == Action.PROPOSE_INCOME ? TransactionType.INCOME : TransactionType.EXPENSE;
        Category category;
        if (input.categoryId() != null) {
            category = finance.category(owner, input.categoryId());
            if (category.type() != type || (intent.categoryName() != null && !intent.categoryName().isBlank()
                    && !category.name().equalsIgnoreCase(intent.categoryName().strip()))) {
                return clarify(owner, input, intent.action(), "assistant.need-category");
            }
        } else {
            if (intent.categoryName() == null || intent.categoryName().isBlank() || intent.categoryName().length() > 80) {
                return clarify(owner, input, intent.action(), "assistant.need-category");
            }
            if (!AssistantEvidence.fold(input.message()).contains(AssistantEvidence.fold(intent.categoryName().strip()))) {
                return clarify(owner, input, intent.action(), "assistant.need-category");
            }
            var matches = finance.categoryMatches(owner, type, intent.categoryName().strip());
            if (matches.size() != 1) return clarify(owner, input, intent.action(), "assistant.need-category");
            category = matches.get(0);
        }
        LocalDate date = input.referenceDate();
        if (date == null) {
            try {
                String value = AssistantEvidence.date(input.message());
                date = "TODAY".equals(value) ? clock.instant().atZone(zone).toLocalDate()
                        : "YESTERDAY".equals(value) ? clock.instant().atZone(zone).toLocalDate().minusDays(1)
                        : value == null ? null : LocalDate.parse(value);
            } catch (DateTimeException exception) { date = null; }
        }
        if (date == null || date.getYear() < 1 || date.getYear() > 9999) return clarify(owner, input, intent.action(), "assistant.need-date");
        Instant occurred = date.atStartOfDay(zone).toInstant();
        int utcYear = occurred.atOffset(ZoneOffset.UTC).getYear();
        if (utcYear < 1 || utcYear > 9999) return clarify(owner, input, intent.action(), "assistant.need-date");
        var wallet = finance.wallet(owner, input.walletId());
        var proposal = new Proposal(wallet.id(), wallet.name(), category.id(), category.name(), type, amount, date, occurred);
        Instant now = now();
        return new Result(new AssistantCommand(UUID.randomUUID(), owner, intent.action(), Status.PENDING, mode,
                zone.getId(), "assistant.proposal", now, now.plusSeconds(600), proposal, null), null);
    }

    public Result confirm(UUID owner, UUID id, String correlationId) {
        return unit.write(() -> {
            var command = store.lock(owner, id).orElseThrow(() -> new AssistantFailure(AssistantFailure.Reason.NOT_FOUND));
            if (command.status() == Status.CONFIRMED) {
                finance.entry(owner, command.transactionId());
                return new Result(command, null);
            }
            if (command.status() != Status.PENDING || command.proposal() == null) throw new AssistantFailure(AssistantFailure.Reason.NOT_CONFIRMABLE);
            if (command.effectiveStatus(clock.instant()) == Status.EXPIRED) throw new AssistantFailure(AssistantFailure.Reason.EXPIRED);
            var proposal = command.proposal();
            var posted = finance.post(owner, command.id(), proposal.walletId(), proposal.categoryId(), proposal.type(),
                    proposal.amount().decimal(), proposal.occurredAt(), "");
            var confirmed = command.confirmed(posted.view().entry().id());
            store.confirm(confirmed, correlationId, now());
            return new Result(confirmed, null);
        });
    }

    public PageResult<AssistantCommand> history(UUID owner, PageRequest page) {
        return unit.read(() -> PageResult.of(store.history(owner, page), store.count(owner), page));
    }
    public AssistantCommand command(UUID owner, UUID id) {
        return unit.read(() -> store.find(owner, id).orElseThrow(() -> new AssistantFailure(AssistantFailure.Reason.NOT_FOUND)));
    }

    private Result answered(UUID owner, Input input, Action action, Data data) { return simple(owner, input, action, Status.ANSWERED, "assistant.answered", data); }
    private Result clarify(UUID owner, Input input, Action action, String key) { return simple(owner, input, action, Status.NEEDS_CLARIFICATION, key, null); }
    private Result simple(UUID owner, Input input, Action action, Status status, String key, Data data) {
        return new Result(new AssistantCommand(UUID.randomUUID(), owner, action, status, mode, input.timeZone(), key, now(), null, null, null), data);
    }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }
    private void validate(Input input) {
        if (input.message() == null || input.message().isBlank() || input.message().length() > 2000 || input.message().indexOf('\0') >= 0
                || !StandardCharsets.UTF_8.newEncoder().canEncode(input.message())) throw AssistantFailure.invalid("message", "message");
        if (mode == Mode.OPENAI && !input.providerConsent()) throw AssistantFailure.invalid("providerConsent", "consent");
    }
    private static ZoneId zone(String value) {
        try { if (value != null && value.length() <= 80) return ZoneId.of(value); }
        catch (DateTimeException ignored) { }
        throw AssistantFailure.invalid("timeZone", "zone");
    }
}
