package com.lumora.adapters.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import com.lumora.application.finance.PageRequest;
import com.lumora.application.port.out.AssistantStore;
import com.lumora.domain.assistant.*;
import com.lumora.domain.finance.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;
import static com.lumora.domain.assistant.AssistantCommand.*;

@Repository
public class JdbcAssistantStore implements AssistantStore {
    private final NamedParameterJdbcTemplate jdbc;
    public JdbcAssistantStore(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(AssistantCommand command) {
        var proposal = command.proposal();
        var params = owner(command.owner()).addValue("id", command.id()).addValue("intent", command.intent().name())
                .addValue("status", command.status().name()).addValue("mode", command.mode().name())
                .addValue("zone", command.timeZone()).addValue("message", command.messageKey())
                .addValue("created", time(command.createdAt())).addValue("expires", time(command.expiresAt()))
                .addValue("wallet", proposal == null ? null : proposal.walletId()).addValue("walletName", proposal == null ? null : proposal.walletName())
                .addValue("category", proposal == null ? null : proposal.categoryId()).addValue("categoryName", proposal == null ? null : proposal.categoryName())
                .addValue("type", proposal == null ? null : proposal.type().name()).addValue("amount", proposal == null ? null : proposal.amount().value())
                .addValue("date", proposal == null ? null : proposal.referenceDate()).addValue("occurred", proposal == null ? null : time(proposal.occurredAt()));
        jdbc.update("""
                INSERT INTO lumora.assistant_commands (id,user_id,intent,status,mode,time_zone,message_key,created_at,expires_at,
                    wallet_id,wallet_name,category_id,category_name,type,amount,reference_date,occurred_at)
                VALUES (:id,:owner,:intent,:status,:mode,:zone,:message,:created,:expires,:wallet,:walletName,:category,:categoryName,:type,:amount,:date,:occurred)
                """, params);
    }

    @Override
    public Optional<AssistantCommand> find(UUID owner, UUID id) {
        return jdbc.query("SELECT * FROM lumora.assistant_commands WHERE user_id=:owner AND id=:id", owner(owner).addValue("id", id), COMMAND).stream().findFirst();
    }

    @Override
    public Optional<AssistantCommand> lock(UUID owner, UUID id) {
        return jdbc.query("SELECT * FROM lumora.assistant_commands WHERE user_id=:owner AND id=:id FOR UPDATE",
                owner(owner).addValue("id", id), COMMAND).stream().findFirst();
    }

    @Override
    public void confirm(AssistantCommand command, String correlationId, Instant confirmedAt) {
        var params = owner(command.owner()).addValue("id", command.id()).addValue("transaction", command.transactionId())
                .addValue("correlation", correlationId).addValue("created", time(confirmedAt));
        if (jdbc.update("UPDATE lumora.assistant_commands SET status='CONFIRMED',message_key='assistant.confirmed',transaction_id=:transaction WHERE id=:id AND user_id=:owner AND status='PENDING'", params) != 1) {
            throw new IllegalStateException("Locked command update failed");
        }
        jdbc.update("""
                INSERT INTO lumora.assistant_audit_events (command_id,user_id,transaction_id,action,correlation_id,created_at)
                VALUES (:id,:owner,:transaction,'CONFIRMED',:correlation,:created)
                """, params);
    }

    @Override
    public List<AssistantCommand> history(UUID owner, PageRequest page) {
        return jdbc.query("SELECT * FROM lumora.assistant_commands WHERE user_id=:owner ORDER BY created_at DESC,id DESC LIMIT :size OFFSET :offset",
                owner(owner).addValue("size", page.size()).addValue("offset", page.offset()), COMMAND);
    }
    @Override
    public long count(UUID owner) {
        return jdbc.queryForObject("SELECT count(*) FROM lumora.assistant_commands WHERE user_id=:owner", owner(owner), Long.class);
    }
    private static MapSqlParameterSource owner(UUID owner) { return new MapSqlParameterSource("owner", owner); }
    private static OffsetDateTime time(Instant value) { return value == null ? null : value.atOffset(ZoneOffset.UTC); }
    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class); return value == null ? null : value.toInstant();
    }
    private static final RowMapper<AssistantCommand> COMMAND = (row, number) -> {
        UUID wallet = row.getObject("wallet_id", UUID.class);
        Proposal proposal = wallet == null ? null : new Proposal(wallet, row.getString("wallet_name"), row.getObject("category_id", UUID.class),
                row.getString("category_name"), TransactionType.valueOf(row.getString("type")), new Money(row.getBigDecimal("amount")),
                row.getObject("reference_date", LocalDate.class), instant(row, "occurred_at"));
        return new AssistantCommand(row.getObject("id", UUID.class), row.getObject("user_id", UUID.class), AssistantIntent.Action.valueOf(row.getString("intent")),
                Status.valueOf(row.getString("status")), Mode.valueOf(row.getString("mode")), row.getString("time_zone"), row.getString("message_key"),
                instant(row, "created_at"), instant(row, "expires_at"), proposal, row.getObject("transaction_id", UUID.class));
    };
}
