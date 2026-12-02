package com.lumora.adapters.in.rest;

import org.springframework.http.HttpStatus;

/** Stable public identifiers cataloged in Docs/error-catalog.yaml. */
public enum ApiError {
    ASSISTANT_AUDIO_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "audio.too-large"),
    ASSISTANT_AUDIO_UNSUPPORTED(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "audio.unsupported"),
    ASSISTANT_SPEECH_NOT_FOUND(HttpStatus.NOT_FOUND, "audio.speech-not-found"),
    ASSISTANT_COMMAND_NOT_FOUND(HttpStatus.NOT_FOUND, "assistant.command-not-found"),
    ASSISTANT_COMMAND_EXPIRED(HttpStatus.CONFLICT, "assistant.command-expired"),
    ASSISTANT_COMMAND_NOT_CONFIRMABLE(HttpStatus.CONFLICT, "assistant.not-confirmable"),
    ASSISTANT_PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "assistant.provider-unavailable"),
    ASSISTANT_INVALID_RESPONSE(HttpStatus.BAD_GATEWAY, "assistant.invalid-response"),
    ASSISTANT_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "assistant.rate-limited"),
    ASSISTANT_DATABASE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "assistant.database-unavailable"),
    WALLET_NOT_FOUND(HttpStatus.NOT_FOUND, "finance.wallet-not-found"),
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "finance.category-not-found"),
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "finance.transaction-not-found"),
    WALLET_INSUFFICIENT_FUNDS(HttpStatus.CONFLICT, "finance.insufficient-funds"),
    WALLET_BALANCE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "finance.balance-limit"),
    TX_IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "finance.idempotency-conflict"),
    FINANCE_DATABASE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "finance.database-unavailable"),
    USER_EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "auth.email-exists"),
    AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "auth.invalid-credentials"),
    AUTH_UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "auth.unauthenticated"),
    AUTH_FORBIDDEN(HttpStatus.FORBIDDEN, "auth.forbidden"),
    AUTH_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "auth.rate-limited"),
    AUTH_DATABASE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "auth.database-unavailable"),
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "validation.failed");

    private final HttpStatus status;
    private final String messageKey;

    ApiError(HttpStatus status, String messageKey) {
        this.status = status;
        this.messageKey = messageKey;
    }

    public HttpStatus status() { return status; }
    public String messageKey() { return messageKey; }
}
