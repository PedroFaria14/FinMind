package com.lumora.adapters.out.ai;

import java.io.IOException;
import java.util.Base64;
import com.lumora.application.port.out.AudioProvider;
import com.lumora.domain.audio.AudioFormats;

/** Fixed, labeled demonstrations. It neither recognizes uploads nor synthesizes the supplied response. */
public final class MockAudioProvider implements AudioProvider {
    private final byte[] demo;
    public MockAudioProvider() {
        try (var resource = getClass().getResourceAsStream("/audio-demo.mp3.base64")) {
            if (resource == null) throw new IllegalStateException("Missing demonstration audio fixture");
            demo = Base64.getMimeDecoder().decode(resource.readAllBytes()); AudioFormats.mp3(demo);
        } catch (IOException exception) { throw new IllegalStateException("Cannot load demonstration audio fixture"); }
    }
    @Override public boolean transcriptionAvailable() { return true; }
    @Override public boolean speechAvailable() { return true; }
    @Override public String transcribe(byte[] wav) { return "Gastei 45 reais com Alimentação hoje"; }
    @Override public byte[] speak(String controlledText) { return demo.clone(); }
}
