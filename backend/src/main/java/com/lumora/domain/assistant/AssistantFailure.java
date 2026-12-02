package com.lumora.domain.assistant;

public final class AssistantFailure extends RuntimeException {
    public enum Reason { NOT_FOUND, EXPIRED, NOT_CONFIRMABLE, PROVIDER_UNAVAILABLE, INVALID_RESPONSE, RATE_LIMITED, INVALID_INPUT }
    private final Reason reason;
    private final String field;
    private final String rule;
    private final long retryAfter;
    public AssistantFailure(Reason reason) { this(reason, null, null, 1); }
    private AssistantFailure(Reason reason, String field, String rule, long retryAfter) {
        super(reason.name()); this.reason = reason; this.field = field; this.rule = rule; this.retryAfter = retryAfter;
    }
    public static AssistantFailure invalid(String field, String rule) { return new AssistantFailure(Reason.INVALID_INPUT, field, rule, 0); }
    public static AssistantFailure limited(long seconds) { return new AssistantFailure(Reason.RATE_LIMITED, null, null, Math.max(1, seconds)); }
    public Reason reason() { return reason; }
    public String field() { return field; }
    public String rule() { return rule; }
    public long retryAfter() { return retryAfter; }
}
