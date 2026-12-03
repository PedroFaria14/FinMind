package com.lumora.application.assistant;

import java.time.*;
import java.util.UUID;
import com.lumora.application.finance.*;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.*;
import com.lumora.domain.finance.*;
import org.junit.jupiter.api.Test;
import static com.lumora.domain.assistant.AssistantIntent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AssistantServiceTest {
    private final FinanceService finance = mock(FinanceService.class);
    private final FinanceUnitOfWork unit = mock(FinanceUnitOfWork.class);
    private final AssistantStore store = mock(AssistantStore.class);
    private final AssistantInterpreter interpreter = mock(AssistantInterpreter.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-01T01:00:00Z"), ZoneOffset.UTC);
    private final UUID owner = UUID.randomUUID();

    private AssistantService service(AssistantCommand.Mode mode) {
        doAnswer(value -> ((java.util.function.Supplier<?>) value.getArgument(0)).get()).when(unit).write(any());
        return new AssistantService(finance, unit, store, interpreter, clock, mode);
    }
    private AssistantService.Input input(String message, boolean consent) {
        return new AssistantService.Input(message, "America/Sao_Paulo", null, null, null, consent);
    }

    @Test
    void openAiConsentIsRequiredBeforeTheInterpreterOrFinancialQueries() {
        for (var mode : new AssistantCommand.Mode[] {AssistantCommand.Mode.OPENAI, AssistantCommand.Mode.GEMINI}) {
            assertThatThrownBy(() -> service(mode).chat(owner, input("qual meu saldo?", false)))
                    .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.field()).isEqualTo("providerConsent"));
        }
        verifyNoInteractions(interpreter, finance, store);
    }
    @Test
    void resolvesTodayInExplicitUserZoneRatherThanServerUtc() {
        when(interpreter.interpret(anyString())).thenReturn(new AssistantIntent(Action.SUMMARY, null, null, null, AssistantIntent.Period.TODAY, null));
        service(AssistantCommand.Mode.MOCK).chat(owner, input("Quanto gastei hoje?", false));
        var filter = org.mockito.ArgumentCaptor.forClass(StatementFilter.class);
        verify(finance).expenseSummary(eq(owner), filter.capture());
        assertThat(filter.getValue().from()).isEqualTo(Instant.parse("2026-11-30T03:00:00Z"));
        assertThat(filter.getValue().to()).isEqualTo(Instant.parse("2026-12-01T03:00:00Z"));
    }
    @Test
    void missingWalletOnlyClarifiesAndNeverWritesFinancialState() {
        when(interpreter.interpret(anyString())).thenReturn(new AssistantIntent(Action.PROPOSE_EXPENSE, "45.00", null, "TODAY", null, null));
        var result = service(AssistantCommand.Mode.MOCK).chat(owner, input("Gastei 45 hoje", false));
        assertThat(result.command().status()).isEqualTo(AssistantCommand.Status.NEEDS_CLARIFICATION);
        verifyNoInteractions(finance);
    }
    @Test
    void rejectsInventedAmountsAndDatesEvenWhenTheModelSuggestsThem() {
        var wallet = new Wallet(UUID.randomUUID(), owner, "Principal", Money.zero(), clock.instant());
        var category = new Category(UUID.randomUUID(), owner, "Alimentação", TransactionType.EXPENSE, clock.instant());
        when(finance.wallet(owner, wallet.id())).thenReturn(wallet); when(finance.category(owner, category.id())).thenReturn(category);
        when(interpreter.interpret(anyString())).thenReturn(new AssistantIntent(Action.PROPOSE_EXPENSE, "500", null, "TODAY", null, null));
        var request = new AssistantService.Input("Gastei 45 hoje", "America/Sao_Paulo", wallet.id(), category.id(), null, false);
        assertThat(service(AssistantCommand.Mode.MOCK).chat(owner, request).command().messageKey()).isEqualTo("assistant.need-amount");
        when(interpreter.interpret(anyString())).thenReturn(new AssistantIntent(Action.PROPOSE_EXPENSE, "45", null, "2020-01-01", null, null));
        var missingDate = new AssistantService.Input("Gastei 45", request.timeZone(), wallet.id(), category.id(), null, false);
        assertThat(service(AssistantCommand.Mode.MOCK).chat(owner, missingDate).command().messageKey()).isEqualTo("assistant.need-date");
        verify(finance, never()).post(any(), any(), any(), any(), any(), any(), any(), any());
    }
    @Test
    void rejectsInvalidZonesWithoutInvokingAProvider() {
        var bad = new AssistantService.Input("Saldo", "not/a/zone", null, null, null, false);
        assertThatThrownBy(() -> service(AssistantCommand.Mode.MOCK).chat(owner, bad)).isInstanceOf(AssistantFailure.class);
        verifyNoInteractions(interpreter);
    }
    @Test
    void amountEvidenceExcludesDatesNegativesAndExponentNotation() {
        assertThat(AssistantEvidence.containsAmount("Em 2026-12-01 gastei 45,00", Money.positive("45"))).isTrue();
        assertThat(AssistantEvidence.containsAmount("Em 2026-12-01", Money.positive("12"))).isFalse();
        assertThat(AssistantEvidence.containsAmount("gastei -45", Money.positive("45"))).isFalse();
        assertThat(AssistantEvidence.containsAmount("gastei 1e3", Money.positive("1"))).isFalse();
        assertThat(AssistantEvidence.containsAmount("gastei 45 ou 50 hoje", Money.positive("45"))).isFalse();
        assertThat(AssistantEvidence.date("Gastei 45 hoje ou ontem")).isNull();
    }

    @Test
    void obviousCompoundCommandsClarifyWithoutCallingAProvider() {
        var result = service(AssistantCommand.Mode.MOCK).chat(owner, input("Recebi 100 e gastei 45 hoje", false));
        assertThat(result.command().status()).isEqualTo(AssistantCommand.Status.NEEDS_CLARIFICATION);
        verifyNoInteractions(interpreter, finance);
        assertThat(service(AssistantCommand.Mode.MOCK).chat(owner, input("Gastei 45 dólares hoje", false)).command().status())
                .isEqualTo(AssistantCommand.Status.NEEDS_CLARIFICATION);
        verifyNoInteractions(interpreter, finance);
    }
}
