package com.lumora.domain.audio;

/** Bounded container validation; no shell, external decoder or untrusted filename is used. */
public final class AudioFormats {
    public static final int MAX_BYTES = 2_000_000;
    private AudioFormats() {}

    public static void wav(byte[] bytes) {
        wav(bytes, 16000, 32000);
    }

    public static void speechWav(byte[] bytes) {
        try { wav(bytes, 24000, 2); }
        catch (AudioFailure failure) { throw new IllegalArgumentException("Invalid synthesized WAV response"); }
    }

    private static void wav(byte[] bytes, int sampleRate, int minimumBytes) {
        if (bytes == null || bytes.length == 0) throw new AudioFailure(AudioFailure.Reason.INVALID);
        if (bytes.length > MAX_BYTES) throw new AudioFailure(AudioFailure.Reason.TOO_LARGE);
        if (bytes.length < 12 || !tag(bytes, 0, "RIFF") || !tag(bytes, 8, "WAVE")) throw new AudioFailure(AudioFailure.Reason.UNSUPPORTED);
        if (le32(bytes, 4) + 8 != bytes.length) throw new AudioFailure(AudioFailure.Reason.INVALID);
        int offset = 12, chunks = 0; boolean format = false, data = false;
        while (offset < bytes.length) {
            if (++chunks > 32 || offset + 8 > bytes.length) throw new AudioFailure(AudioFailure.Reason.INVALID);
            long length = le32(bytes, offset + 4); long end = offset + 8L + length;
            if (end > bytes.length) throw new AudioFailure(AudioFailure.Reason.INVALID);
            int start = offset + 8;
            if (tag(bytes, offset, "fmt ")) {
                if (format || length < 16) throw new AudioFailure(AudioFailure.Reason.INVALID);
                format = true;
                if (le16(bytes, start) != 1 || le16(bytes, start + 2) != 1 || le32(bytes, start + 4) != sampleRate
                        || le32(bytes, start + 8) != sampleRate * 2L || le16(bytes, start + 12) != 2 || le16(bytes, start + 14) != 16) {
                    throw new AudioFailure(AudioFailure.Reason.UNSUPPORTED);
                }
            } else if (tag(bytes, offset, "data")) {
                if (!format || data || length == 0 || length % 2 != 0) throw new AudioFailure(AudioFailure.Reason.INVALID);
                if (length > 60L * sampleRate * 2) throw new AudioFailure(AudioFailure.Reason.TOO_LARGE);
                if (length < minimumBytes) throw new AudioFailure(AudioFailure.Reason.INVALID);
                data = true;
            }
            long next = end + (length & 1);
            if (next > bytes.length) throw new AudioFailure(AudioFailure.Reason.INVALID);
            offset = (int) next;
        }
        if (!format || !data) throw new AudioFailure(AudioFailure.Reason.INVALID);
    }

    /** Checks MP3 frame boundaries, not just an ID3 prefix. Decoding is separately tested in a real browser. */
    public static void mp3(byte[] bytes) {
        if (bytes == null || bytes.length < 24 || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Invalid MP3 response");
        int offset = 0, frames = 0;
        if (tag(bytes, 0, "ID3")) {
            if (bytes.length < 10) throw new IllegalArgumentException("Invalid MP3 response");
            int size = 0;
            for (int index = 6; index < 10; index++) {
                if ((bytes[index] & 128) != 0) throw new IllegalArgumentException("Invalid MP3 response");
                size = (size << 7) | (bytes[index] & 127);
            }
            long next = 10L + size + ((bytes[5] & 16) == 0 ? 0 : 10);
            if (next > bytes.length) throw new IllegalArgumentException("Invalid MP3 response");
            offset = (int) next;
        }
        while (offset < bytes.length) {
            if (bytes.length - offset == 128 && tag(bytes, offset, "TAG")) { offset += 128; break; }
            if (offset + 4 > bytes.length) throw new IllegalArgumentException("Invalid MP3 response");
            int header = ((bytes[offset] & 255) << 24) | ((bytes[offset + 1] & 255) << 16) | ((bytes[offset + 2] & 255) << 8) | (bytes[offset + 3] & 255);
            int version = (header >>> 19) & 3, layer = (header >>> 17) & 3, rate = (header >>> 10) & 3, bitrate = (header >>> 12) & 15;
            if ((header & 0xffe00000) != 0xffe00000 || version == 1 || layer != 1 || rate == 3 || bitrate == 0 || bitrate == 15) throw new IllegalArgumentException("Invalid MP3 response");
            int[] rates = {44100, 48000, 32000};
            int[] high = {0,32,40,48,56,64,80,96,112,128,160,192,224,256,320};
            int[] low = {0,8,16,24,32,40,48,56,64,80,96,112,128,144,160};
            int sampleRate = rates[rate] / (version == 3 ? 1 : version == 2 ? 2 : 4);
            int frame = (version == 3 ? 144 : 72) * (version == 3 ? high[bitrate] : low[bitrate]) * 1000 / sampleRate + ((header >>> 9) & 1);
            if (frame < 24 || offset + frame > bytes.length) throw new IllegalArgumentException("Invalid MP3 response");
            offset += frame; frames++;
        }
        if (frames < 2 || offset != bytes.length) throw new IllegalArgumentException("Invalid MP3 response");
    }
    private static boolean tag(byte[] bytes, int offset, String value) {
        if (offset + value.length() > bytes.length) return false;
        for (int i = 0; i < value.length(); i++) if ((bytes[offset + i] & 255) != value.charAt(i)) return false;
        return true;
    }
    private static int le16(byte[] bytes, int offset) { return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8); }
    private static long le32(byte[] bytes, int offset) { return Integer.toUnsignedLong(le16(bytes, offset) | (le16(bytes, offset + 2) << 16)); }
}
