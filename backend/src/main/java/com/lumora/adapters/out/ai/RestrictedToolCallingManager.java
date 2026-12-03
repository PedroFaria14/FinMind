package com.lumora.adapters.out.ai;

import java.util.*;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.lumora.domain.assistant.*;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.*;
import org.springframework.ai.tool.definition.ToolDefinition;

/** Validate before framework dispatch/logging. No unknown tool, extra owner argument or parallel action is accepted. */
public final class RestrictedToolCallingManager implements ToolCallingManager {
    private final ToolCallingManager delegate = ToolCallingManager.builder().toolExecutionExceptionProcessor(exception -> {
        throw invalid();
    }).build();
    private final ObjectMapper json = JsonMapper.builder(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()).build();
    private static final Map<String, Set<String>> FIELDS = Map.of(
            "getBalance", Set.of(), "listTransactions", Set.of("period", "type"), "summarizeExpenses", Set.of("period"),
            "proposeIncome", Set.of("amount", "categoryName", "date"), "proposeExpense", Set.of("amount", "categoryName", "date"));

    public static boolean supportsTool(String name) { return FIELDS.containsKey(name); }

    @Override public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions options) { return delegate.resolveToolDefinitions(options); }
    @Override public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse response) {
        var calls = response.getResults().stream().flatMap(result -> result.getOutput().getToolCalls().stream()).toList();
        if (calls.size() != 1) throw invalid();
        var call = calls.get(0);
        if (!FIELDS.containsKey(call.name()) || call.arguments() == null || call.arguments().length() > 2048) throw invalid();
        try {
            var body = json.readTree(call.arguments());
            if (!body.isObject()) throw invalid();
            Set<String> fields = new HashSet<>(body.propertyNames());
            if (!fields.equals(FIELDS.get(call.name()))) throw invalid();
            for (String field : fields) if (!body.get(field).isTextual() || body.get(field).textValue().length() > 80) throw invalid();
            if (body.has("period")) AssistantIntent.Period.valueOf(body.get("period").textValue());
            if (body.has("type") && !Set.of("INCOME", "EXPENSE", "ALL").contains(body.get("type").textValue())) throw invalid();
            if (body.has("amount") && body.get("amount").textValue().length() > 20) throw invalid();
        } catch (Exception exception) { throw invalid(); }
        return delegate.executeToolCalls(prompt, response);
    }
    private static AssistantFailure invalid() { return new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE); }
}
