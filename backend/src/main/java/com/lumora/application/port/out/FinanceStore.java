package com.lumora.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.lumora.application.finance.EntryView;
import com.lumora.application.finance.PageRequest;
import com.lumora.application.finance.StatementFilter;
import com.lumora.application.finance.ExpenseSummary;
import com.lumora.domain.finance.*;

/** All lookups are explicitly owner-scoped, including row locks and idempotency keys. */
public interface FinanceStore {
    void insertWallet(Wallet wallet);
    Optional<Wallet> wallet(UUID owner, UUID id);
    Optional<Wallet> lockWallet(UUID owner, UUID id);
    void updateBalance(Wallet wallet);
    List<Wallet> wallets(UUID owner, PageRequest page);
    long walletCount(UUID owner);
    void insertCategory(Category category);
    Optional<Category> category(UUID owner, UUID id);
    List<Category> categories(UUID owner, TransactionType type, PageRequest page);
    long categoryCount(UUID owner, TransactionType type);
    boolean reserve(UUID owner, UUID key, UUID transactionId);
    Optional<EntryView> entryByKey(UUID owner, UUID key);
    void insertEntry(LedgerEntry entry);
    Optional<EntryView> entry(UUID owner, UUID id);
    List<EntryView> entries(UUID owner, StatementFilter filter, PageRequest page);
    long entryCount(UUID owner, StatementFilter filter);
    List<Category> categoryMatches(UUID owner, TransactionType type, String name);
    ExpenseSummary expenseSummary(UUID owner, StatementFilter filter);
}
