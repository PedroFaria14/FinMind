package com.lumora.application.port.out;

public interface AudioProvider {
    boolean transcriptionAvailable();
    boolean speechAvailable();
    String transcribe(byte[] wav);
    byte[] speak(String controlledText);
}
