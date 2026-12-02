package com.lumora.adapters.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.lumora.application.finance.*;
import com.lumora.application.port.out.FinanceStore;
import com.lumora.domain.finance.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Parameterized SQL participates in the same DataSource transaction manager as JPA. */
@Repository
public class JdbcFinanceStore implements FinanceStore {
    private static final String ENTRY_SELECT = """
            SELECT t.*, w.name AS wallet_name, c.name AS category_name
            FROM lumora.transactions t
            JOIN lumora.wallets w ON w.id = t.wallet_id AND w.user_id = t.user_id
            JOIN lumora.categories c ON c.id = t.category_id AND c.user_id = t.user_id
            """;
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcFinanceStore(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insertWallet(Wallet wallet) {
        jdbc.update("""
                INSERT INTO lumora.wallets (id,user_id,name,balance,currency,created_at)
                VALUES (:id,:owner,:name,0,'BRL',:created)
                """, owner(wallet.owner()).addValue("id", wallet.id()).addValue("name", wallet.name())
                .addValue("created", wallet.createdAt().atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Optional<Wallet> wallet(UUID owner, UUID id) { return wallet(owner, id, false); }

    @Override
    public Optional<Wallet> lockWallet(UUID owner, UUID id) { return wallet(owner, id, true); }

    private Optional<Wallet> wallet(UUID owner, UUID id, boolean lock) {
        return first(jdbc.query("SELECT * FROM lumora.wallets WHERE user_id=:owner AND id=:id" +
                (lock ? " FOR UPDATE" : ""), owner(owner).addValue("id", id), WALLET));
    }

    @Override
    public void updateBalance(Wallet wallet) {
        int changed = jdbc.update("UPDATE lumora.wallets SET balance=:balance WHERE user_id=:owner AND id=:id",
                owner(wallet.owner()).addValue("id", wallet.id()).addValue("balance", wallet.balance().value()));
        if (changed != 1) throw new IllegalStateException("Locked wallet update failed");
    }

    @Override
    public List<Wallet> wallets(UUID owner, PageRequest page) {
        return jdbc.query("SELECT * FROM lumora.wallets WHERE user_id=:owner ORDER BY created_at DESC,id DESC LIMIT :size OFFSET :offset",
                paged(owner(owner), page), WALLET);
    }

    @Override
    public long walletCount(UUID owner) {
        return jdbc.queryForObject("SELECT count(*) FROM lumora.wallets WHERE user_id=:owner", owner(owner), Long.class);
    }

    @Override
    public void insertCategory(Category category) {
        jdbc.update("""
                INSERT INTO lumora.categories (id,user_id,name,type,created_at)
                VALUES (:id,:owner,:name,:type,:created)
                """, owner(category.owner()).addValue("id", category.id()).addValue("name", category.name())
                .addValue("type", category.type().name()).addValue("created", category.createdAt().atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Optional<Category> category(UUID owner, UUID id) {
        return first(jdbc.query("SELECT * FROM lumora.categories WHERE user_id=:owner AND id=:id", owner(owner).addValue("id", id), CATEGORY));
    }

    @Override
    public List<Category> categories(UUID owner, TransactionType type, PageRequest page) {
        String typeFilter = type == null ? "" : " AND type=:type";
        return jdbc.query("SELECT * FROM lumora.categories WHERE user_id=:owner" + typeFilter +
                        " ORDER BY created_at DESC,id DESC LIMIT :size OFFSET :offset",
                paged(owner(owner).addValue("type", type == null ? null : type.name()), page), CATEGORY);
    }

    @Override
    public long categoryCount(UUID owner, TransactionType type) {
        return jdbc.queryForObject("SELECT count(*) FROM lumora.categories WHERE user_id=:owner" +
                        (type == null ? "" : " AND type=:type"),
                owner(owner).addValue("type", type == null ? null : type.name()), Long.class);
    }

    @Override
    public boolean reserve(UUID owner, UUID key, UUID transactionId) {
        return jdbc.update("""
                INSERT INTO lumora.transaction_requests (user_id,request_key,transaction_id)
                VALUES (:owner,:key,:id) ON CONFLICT (user_id,request_key) DO NOTHING
                """, owner(owner).addValue("key", key).addValue("id", transactionId)) == 1;
    }

    @Override
    public Optional<EntryView> entryByKey(UUID owner, UUID key) {
        return first(jdbc.query(ENTRY_SELECT + """
                JOIN lumora.transaction_requests r ON r.transaction_id=t.id AND r.user_id=t.user_id
                WHERE t.user_id=:owner AND r.request_key=:key
                """, owner(owner).addValue("key", key), ENTRY));
    }

    @Override
    public void insertEntry(LedgerEntry entry) {
        jdbc.update("""
                INSERT INTO lumora.transactions (id,user_id,wallet_id,category_id,type,amount,currency,occurred_at,description,created_at)
                VALUES (:id,:owner,:wallet,:category,:type,:amount,'BRL',:occurred,:description,:created)
                """, owner(entry.owner()).addValue("id", entry.id()).addValue("wallet", entry.walletId())
                .addValue("category", entry.categoryId()).addValue("type", entry.type().name())
                .addValue("amount", entry.amount().value()).addValue("occurred", entry.occurredAt().atOffset(ZoneOffset.UTC))
                .addValue("description", entry.description()).addValue("created", entry.createdAt().atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Optional<EntryView> entry(UUID owner, UUID id) {
        return first(jdbc.query(ENTRY_SELECT + " WHERE t.user_id=:owner AND t.id=:id", owner(owner).addValue("id", id), ENTRY));
    }

    @Override
    public List<EntryView> entries(UUID owner, StatementFilter filter, PageRequest page) {
        return jdbc.query(ENTRY_SELECT + filterSql(filter) + " ORDER BY t.occurred_at DESC,t.id DESC LIMIT :size OFFSET :offset",
                paged(filterParams(owner, filter), page), ENTRY);
    }

    @Override
    public long entryCount(UUID owner, StatementFilter filter) {
        return jdbc.queryForObject("SELECT count(*) FROM lumora.transactions t" + filterSql(filter), filterParams(owner, filter), Long.class);
    }

    @Override
    public List<Category> categoryMatches(UUID owner, TransactionType type, String name) {
        return jdbc.query("SELECT * FROM lumora.categories WHERE user_id=:owner AND type=:type AND lower(name)=lower(:name) LIMIT 2",
                owner(owner).addValue("type", type.name()).addValue("name", name), CATEGORY);
    }

    @Override
    public ExpenseSummary expenseSummary(UUID owner, StatementFilter filter) {
        return jdbc.queryForObject("SELECT coalesce(sum(t.amount),0) AS total, count(*) AS entries FROM lumora.transactions t" +
                        filterSql(filter) + " AND t.type='EXPENSE'", filterParams(owner, filter),
                (result, row) -> new ExpenseSummary(result.getBigDecimal("total"), result.getLong("entries"), filter.from(), filter.to()));
    }

    private static String filterSql(StatementFilter filter) {
        return " WHERE t.user_id=:owner" + (filter.walletId() == null ? "" : " AND t.wallet_id=:wallet")
                + (filter.categoryId() == null ? "" : " AND t.category_id=:category")
                + (filter.type() == null ? "" : " AND t.type=:type")
                + (filter.from() == null ? "" : " AND t.occurred_at>=:from")
                + (filter.to() == null ? "" : " AND t.occurred_at<:to");
    }

    private static MapSqlParameterSource filterParams(UUID owner, StatementFilter filter) {
        return owner(owner).addValue("wallet", filter.walletId()).addValue("category", filter.categoryId())
                .addValue("type", filter.type() == null ? null : filter.type().name())
                .addValue("from", filter.from() == null ? null : filter.from().atOffset(ZoneOffset.UTC))
                .addValue("to", filter.to() == null ? null : filter.to().atOffset(ZoneOffset.UTC));
    }

    private static MapSqlParameterSource owner(UUID owner) { return new MapSqlParameterSource("owner", owner); }
    private static MapSqlParameterSource paged(MapSqlParameterSource params, PageRequest page) {
        return params.addValue("size", page.size()).addValue("offset", page.offset());
    }
    private static <T> Optional<T> first(List<T> values) { return values.stream().findFirst(); }
    private static java.time.Instant instant(ResultSet result, String field) throws SQLException {
        return result.getObject(field, OffsetDateTime.class).toInstant();
    }
    private static final RowMapper<Wallet> WALLET = (result, row) -> new Wallet(result.getObject("id", UUID.class),
            result.getObject("user_id", UUID.class), result.getString("name"), new Money(result.getBigDecimal("balance")), instant(result, "created_at"));
    private static final RowMapper<Category> CATEGORY = (result, row) -> new Category(result.getObject("id", UUID.class),
            result.getObject("user_id", UUID.class), result.getString("name"), TransactionType.valueOf(result.getString("type")), instant(result, "created_at"));
    private static final RowMapper<EntryView> ENTRY = (result, row) -> new EntryView(new LedgerEntry(result.getObject("id", UUID.class),
            result.getObject("user_id", UUID.class), result.getObject("wallet_id", UUID.class), result.getObject("category_id", UUID.class),
            TransactionType.valueOf(result.getString("type")), new Money(result.getBigDecimal("amount")), instant(result, "occurred_at"),
            result.getString("description"), instant(result, "created_at")), result.getString("wallet_name"), result.getString("category_name"));
}
