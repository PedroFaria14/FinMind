package com.lumora.application.finance;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import com.lumora.application.port.out.FinanceStore;
import com.lumora.application.port.out.FinanceUnitOfWork;
import com.lumora.domain.finance.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FinanceServiceTest {
    private final FinanceStore store = mock(FinanceStore.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC);
    private final UUID owner = UUID.randomUUID();
    private final FinanceUnitOfWork unit = new FinanceUnitOfWork() {
        @Override public <T> T write(Supplier<T> action) { return action.get(); }
        @Override public <T> T read(Supplier<T> action) { return action.get(); }
    };
    private final FinanceService finance = new FinanceService(store, unit, clock);

    @Test
    void newWalletAlwaysStartsAtZero() {
        var result = finance.createWallet(owner, "  Principal  ");
        assertThat(result.name()).isEqualTo("Principal");
        assertThat(result.balance().decimal()).isEqualTo("0.00");
        verify(store).insertWallet(result);
    }

    @Test
    void validatesMoneyBeforeReservingOrLocking() {
        assertThatThrownBy(() -> finance.post(owner, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                TransactionType.INCOME, "0.001", clock.instant(), "")).isInstanceOf(FinanceFailure.class);
        verifyNoInteractions(store);
    }

    @Test
    void createsEntryOnlyAfterLockAndTypeValidation() {
        var wallet = new Wallet(UUID.randomUUID(), owner, "Principal", Money.zero(), clock.instant());
        var category = new Category(UUID.randomUUID(), owner, "Salário", TransactionType.INCOME, clock.instant());
        when(store.reserve(eq(owner), any(), any())).thenReturn(true);
        when(store.lockWallet(owner, wallet.id())).thenReturn(Optional.of(wallet));
        when(store.category(owner, category.id())).thenReturn(Optional.of(category));
        finance.post(owner, UUID.randomUUID(), wallet.id(), category.id(), TransactionType.INCOME, "12.30", clock.instant(), " receita ");
        var changed = ArgumentCaptor.forClass(Wallet.class);
        var order = inOrder(store);
        order.verify(store).reserve(eq(owner), any(), any());
        order.verify(store).lockWallet(owner, wallet.id());
        order.verify(store).category(owner, category.id());
        order.verify(store).updateBalance(changed.capture());
        order.verify(store).insertEntry(any());
        assertThat(changed.getValue().balance().decimal()).isEqualTo("12.30");
    }

    @Test
    void incompatibleCategoryNeverUpdatesBalance() {
        var wallet = new Wallet(UUID.randomUUID(), owner, "Principal", Money.zero(), clock.instant());
        var category = new Category(UUID.randomUUID(), owner, "Despesa", TransactionType.EXPENSE, clock.instant());
        when(store.reserve(eq(owner), any(), any())).thenReturn(true);
        when(store.lockWallet(owner, wallet.id())).thenReturn(Optional.of(wallet));
        when(store.category(owner, category.id())).thenReturn(Optional.of(category));
        assertThatThrownBy(() -> finance.post(owner, UUID.randomUUID(), wallet.id(), category.id(), TransactionType.INCOME,
                "10", clock.instant(), "")).isInstanceOf(FinanceFailure.class);
        verify(store, never()).updateBalance(any());
        verify(store, never()).insertEntry(any());
    }

    @Test
    void boundsPagesAndRejectsReversedPeriods() {
        assertThatThrownBy(() -> new PageRequest(-1, 20)).isInstanceOf(FinanceFailure.class);
        assertThatThrownBy(() -> new PageRequest(0, 101)).isInstanceOf(FinanceFailure.class);
        assertThat(new PageRequest(1_000_000, 100).offset()).isEqualTo(100_000_000L);
        assertThatThrownBy(() -> new StatementFilter(null, null, null, clock.instant(), clock.instant()))
                .isInstanceOf(FinanceFailure.class);
    }

    @Test
    void rejectsMalformedUnicodeBeforeItCanBeChangedByTheDatabaseEncoding() {
        assertThatThrownBy(() -> finance.createWallet(owner, "bad" + '\uD800')).isInstanceOf(FinanceFailure.class);
        assertThatThrownBy(() -> finance.post(owner, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                TransactionType.INCOME, "10", clock.instant(), "bad" + '\uD800')).isInstanceOf(FinanceFailure.class);
        verifyNoInteractions(store);
    }
}
