package com.lumora.application.assistant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import com.lumora.domain.finance.Money;
import com.lumora.domain.finance.FinanceFailure;

/** Ground essential proposal fields in explicit user input, not invented model arguments. */
final class AssistantEvidence {
    private static final Pattern DATE = Pattern.compile("\\b[0-9]{4}-[0-9]{2}-[0-9]{2}\\b");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}.,+\\-])([0-9]{1,17}(?:[.,][0-9]{1,2})?)(?![\\p{L}\\p{N}.,])");
    private AssistantEvidence() {}
    static String fold(String value) { return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }
    static boolean containsAmount(String message, Money amount) {
        var tokens = NUMBER.matcher(DATE.matcher(message).replaceAll(" "));
        var candidates = new java.util.HashSet<Money>();
        while (tokens.find()) {
            try { candidates.add(Money.positive(tokens.group(1).replace(',', '.'))); }
            catch (FinanceFailure ignored) { }
        }
        return candidates.size() == 1 && candidates.contains(amount);
    }
    static String date(String message) {
        String text = fold(message);
        var references = new java.util.HashSet<String>();
        if (Pattern.compile("\\bhoje\\b").matcher(text).find()) references.add("TODAY");
        if (Pattern.compile("\\bontem\\b").matcher(text).find()) references.add("YESTERDAY");
        var date = DATE.matcher(message); while (date.find()) references.add(date.group());
        return references.size() == 1 ? references.iterator().next() : null;
    }
    static boolean multipleActions(String message) {
        var verbs = Pattern.compile("\\b(gastei|paguei|recebi|ganhei)\\b").matcher(fold(message));
        return verbs.find() && verbs.find();
    }
    static boolean unsupportedCurrency(String message) {
        return Pattern.compile("\\b(usd|eur|gbp|btc|eth|dolar(?:es)?|euros?|libras?|bitcoin|ethereum)\\b|[€£₿]")
                .matcher(fold(message)).find();
    }
}
