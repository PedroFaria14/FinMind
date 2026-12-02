package com.lumora.domain.audio;

public final class AudioFailure extends RuntimeException {
    public enum Reason { TOO_LARGE, UNSUPPORTED, INVALID, SPEECH_NOT_FOUND }
    private final Reason reason;
    public AudioFailure(Reason reason) { super(reason.name()); this.reason = reason; }
    public Reason reason() { return reason; }
}
