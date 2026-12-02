package com.lumora.adapters.out.ai;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import com.lumora.application.port.out.AssistantInterpreter;
import com.lumora.domain.assistant.AssistantIntent;
import com.lumora.domain.finance.TransactionType;
import static com.lumora.domain.assistant.AssistantIntent.*;

/** Explicitly simulated, limited Portuguese command examples; not an LLM or fallback for failed cloud calls. */
public class MockAssistantInterpreter implements AssistantInterpreter {
    private static final Pattern AMOUNT = Pattern.compile("^(?:gastei|paguei|recebi|ganhei)\\s+(?:r\\$\\s*)?([0-9]{1,17}(?:[.,][0-9]{1,2})?)(?=\\s|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CATEGORY = Pattern.compile("\\b(?:com|em|de|como)\\s+(.+?)(?:\\s+(?:hoje|ontem|em \\d{4}-\\d{2}-\\d{2}))?[.!?]?$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DATE = Pattern.compile("\\b[0-9]{4}-[0-9]{2}-[0-9]{2}\\b");

    @Override
    public AssistantIntent interpret(String message) {
        String plain = Normalizer.normalize(message, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
        Period period = plain.contains("ontem") ? Period.YESTERDAY : plain.contains("hoje") ? Period.TODAY
                : plain.contains("passado") ? Period.PREVIOUS_MONTH : plain.contains("30 dias") ? Period.LAST_30_DAYS : Period.CURRENT_MONTH;
        if (plain.contains("saldo")) return new AssistantIntent(Action.BALANCE, null, null, null, null, null);
        if ((plain.startsWith("quanto") || plain.startsWith("resumo") || plain.startsWith("total")) && (plain.contains("gaste") || plain.contains("despesa")))
            return new AssistantIntent(Action.SUMMARY, null, null, null, period, TransactionType.EXPENSE);
        if (plain.startsWith("liste") || plain.startsWith("extrato") || plain.startsWith("ultimas")) {
            TransactionType type = plain.contains("despesa") ? TransactionType.EXPENSE : plain.contains("receita") ? TransactionType.INCOME : null;
            return new AssistantIntent(Action.TRANSACTIONS, null, null, null, period, type);
        }
        var amount = AMOUNT.matcher(message.strip());
        if (!amount.find()) return AssistantIntent.clarify();
        Action action = plain.startsWith("recebi") || plain.startsWith("ganhei") ? Action.PROPOSE_INCOME : Action.PROPOSE_EXPENSE;
        var category = CATEGORY.matcher(message.strip());
        String categoryName = category.find() ? category.group(1).strip() : null;
        var date = DATE.matcher(message);
        String reference = plain.contains("hoje") ? "TODAY" : plain.contains("ontem") ? "YESTERDAY" : date.find() ? date.group() : null;
        return new AssistantIntent(action, amount.group(1).replace(',', '.'), categoryName, reference, null, null);
    }
}
