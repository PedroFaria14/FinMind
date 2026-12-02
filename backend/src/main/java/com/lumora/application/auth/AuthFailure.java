package com.lumora.application.auth;

/** Application failures are transport-independent and never contain submitted credentials. */
public final class AuthFailure extends RuntimeException {
    public enum Reason {
        EMAIL_ALREADY_EXISTS, INVALID_CREDENTIALS, UNAUTHENTICATED, INVALID_PASSWORD
    }

    private final Reason reason;

    public AuthFailure(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
