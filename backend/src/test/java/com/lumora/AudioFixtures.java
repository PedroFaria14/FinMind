package com.lumora;

import java.nio.*;
import com.lumora.adapters.out.ai.MockAudioProvider;

/** Deterministic silence and a fixed packaged demo, never paid provider calls. */
public final class AudioFixtures {
    private AudioFixtures() {}
    public static byte[] wav(int samples) {
        var bytes = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.put(new byte[]{'R','I','F','F'}).putInt(bytes.capacity() - 8).put(new byte[]{'W','A','V','E','f','m','t',' '})
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16)
                .put(new byte[]{'d','a','t','a'}).putInt(samples * 2);
        return bytes.array();
    }
    public static byte[] mp3() { return new MockAudioProvider().speak("ignored fixed fixture"); }
}
