package com.lumora.application.finance;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import com.lumora.application.port.out.FinanceStore;
import com.lumora.application.port.out.FinanceUnitOfWork;
import com.lumora.domain.finance.*;

public final class FinanceService {
    private final FinanceStore store;
    private final FinanceUnitOfWork unit;
    private final Clock clock;

    public FinanceService(FinanceStore store, FinanceUnitOfWork unit, Clock clock) {
        this.store = store;
        this.unit = unit;
        this.clock = clock;
    }

    public Wallet createWallet(UUID owner, String name) {
        String normalized = name(name);
        return unit.write(() -> {
            var wallet = new Wallet(UUID.randomUUID(), owner, normalized, Money.zero(), now());
            store.insertWallet(wallet);
            return wallet;
        });
    }

    public Category createCategory(UUID owner, String name, TransactionType type) {
        String normalized = name(name);
        if (type == null) throw FinanceFailure.invalid("type", FinanceFailure.Rule.CATEGORY_TYPE);
        return unit.write(() -> {
            var category = new Category(UUID.randomUUID(), owner, normalized, type, now());
            store.insertCategory(category);
            return category;
        });
    }

    public Wallet wallet(UUID owner, UUID id) {
        return unit.read(() -> ownedWallet(owner, id));
    }

    public PageResult<Wallet> wallets(UUID owner, PageRequest page) {
        return unit.read(() -> PageResult.of(store.wallets(owner, page), store.walletCount(owner), page));
    }

    public PageResult<Category> categories(UUID owner, TransactionType type, PageRequest page) {
        return unit.read(() -> PageResult.of(store.categories(owner, type, page), store.categoryCount(owner, type), page));
    }

    public Category category(UUID owner, UUID id) { return unit.read(() -> ownedCategory(owner, id)); }

    public java.util.List<Category> categoryMatches(UUID owner, TransactionType type, String name) {
        return unit.read(() -> store.categoryMatches(owner, type, name));
    }

    public ExpenseSummary expenseSummary(UUID owner, StatementFilter filter) {
        return unit.read(() -> {
            if (filter.walletId() != null) ownedWallet(owner, filter.walletId());
            if (filter.categoryId() != null) ownedCategory(owner, filter.categoryId());
            return store.expenseSummary(owner, filter);
        });
    }

    public PostResult post(UUID owner, UUID key, UUID walletId, UUID categoryId, TransactionType type,
                           String amount, Instant occurredAt, String description) {
        if (key == null) throw FinanceFailure.invalid("Idempotency-Key", FinanceFailure.Rule.KEY);
        if (walletId == null) throw FinanceFailure.invalid("walletId", FinanceFailure.Rule.ID);
        if (categoryId == null) throw FinanceFailure.invalid("categoryId", FinanceFailure.Rule.ID);
        if (type == null) throw FinanceFailure.invalid("type", FinanceFailure.Rule.CATEGORY_TYPE);
        Money money = Money.positive(amount);
        if (occurredAt == null) throw FinanceFailure.invalid("occurredAt", FinanceFailure.Rule.DATE);
        Instant occurrence = occurredAt.truncatedTo(ChronoUnit.MICROS);
        String text = description == null ? "" : description.strip();
        if (text.length() > 280 || text.indexOf('\0') >= 0 || !java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            throw FinanceFailure.invalid("description", FinanceFailure.Rule.DESCRIPTION);
        }
        return unit.write(() -> {
            UUID id = UUID.randomUUID();
            // The unique reservation waits for any concurrent request with this user's key.
            if (!store.reserve(owner, key, id)) {
                var previous = store.entryByKey(owner, key).orElseThrow(() -> new IllegalStateException("Missing committed entry"));
                if (!previous.entry().samePayload(walletId, categoryId, type, money, occurrence, text)) {
                    throw new FinanceFailure(FinanceFailure.Reason.IDEMPOTENCY_CONFLICT);
                }
                return new PostResult(previous, true);
            }
            var wallet = store.lockWallet(owner, walletId)
                    .orElseThrow(() -> new FinanceFailure(FinanceFailure.Reason.WALLET_NOT_FOUND));
            var category = ownedCategory(owner, categoryId);
            if (category.type() != type) throw FinanceFailure.invalid("categoryId", FinanceFailure.Rule.CATEGORY_TYPE);
            var changed = wallet.apply(type, money);
            var entry = new LedgerEntry(id, owner, walletId, categoryId, type, money, occurrence, text, now());
            store.updateBalance(changed);
            store.insertEntry(entry);
            return new PostResult(new EntryView(entry, wallet.name(), category.name()), false);
        });
    }

    public EntryView entry(UUID owner, UUID id) {
        return unit.read(() -> store.entry(owner, id)
                .orElseThrow(() -> new FinanceFailure(FinanceFailure.Reason.TRANSACTION_NOT_FOUND)));
    }

    public PageResult<EntryView> entries(UUID owner, StatementFilter filter, PageRequest page) {
        return unit.read(() -> {
            if (filter.walletId() != null) ownedWallet(owner, filter.walletId());
            if (filter.categoryId() != null) ownedCategory(owner, filter.categoryId());
            return PageResult.of(store.entries(owner, filter, page), store.entryCount(owner, filter), page);
        });
    }

    private Wallet ownedWallet(UUID owner, UUID id) {
        return store.wallet(owner, id).orElseThrow(() -> new FinanceFailure(FinanceFailure.Reason.WALLET_NOT_FOUND));
    }

    private Category ownedCategory(UUID owner, UUID id) {
        return store.category(owner, id).orElseThrow(() -> new FinanceFailure(FinanceFailure.Reason.CATEGORY_NOT_FOUND));
    }

    private static String name(String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.isBlank() || value.length() > 80 || value.indexOf('\0') >= 0 || !java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw FinanceFailure.invalid("name", FinanceFailure.Rule.NAME);
        }
        return value;
    }

    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }

    public record PostResult(EntryView view, boolean replayed) {}
}
