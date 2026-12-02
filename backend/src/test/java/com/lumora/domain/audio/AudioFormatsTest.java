package com.lumora.domain.audio;

import java.nio.*;
import java.util.Arrays;
import com.lumora.AudioFixtures;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AudioFormatsTest {
    @Test void acceptsTheExactDurationBoundaries() {
        assertThatCode(() -> AudioFormats.wav(AudioFixtures.wav(16000))).doesNotThrowAnyException();
        assertThatCode(() -> AudioFormats.wav(AudioFixtures.wav(960000))).doesNotThrowAnyException();
    }
    @Test void rejectsTooShortTooLongAndTooManyBytes() {
        reject(AudioFixtures.wav(15999), AudioFailure.Reason.INVALID);
        reject(AudioFixtures.wav(960001), AudioFailure.Reason.TOO_LARGE);
        reject(new byte[AudioFormats.MAX_BYTES + 1], AudioFailure.Reason.TOO_LARGE);
    }
    @Test void doesNotTrustAnExtensionOrAnId3PrefixAsWav() {
        reject("ID3-not-a-wav".getBytes(java.nio.charset.StandardCharsets.US_ASCII), AudioFailure.Reason.UNSUPPORTED);
        reject(null, AudioFailure.Reason.INVALID); reject(new byte[0], AudioFailure.Reason.INVALID);
    }
    @Test void rejectsTruncatedChunksAndUnsignedLengthOverflows() {
        var original = AudioFixtures.wav(16000); reject(Arrays.copyOf(original, original.length - 1), AudioFailure.Reason.INVALID);
        ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1);
        reject(original, AudioFailure.Reason.INVALID);
    }
    @Test void rejectsStereoWrongRateFloatAndInconsistentByteRate() {
        for (int offset : new int[]{20, 22, 24, 28, 32, 34}) {
            byte[] wav = AudioFixtures.wav(16000); wav[offset]++;
            reject(wav, AudioFailure.Reason.UNSUPPORTED);
        }
    }
    @Test void rejectsMissingAndDuplicateDataAndFormatChunks() {
        var missing = AudioFixtures.wav(16000); missing[36] = 'x'; reject(missing, AudioFailure.Reason.INVALID);
        for (int source : new int[]{12, 36}) {
            var wav = AudioFixtures.wav(16000); int length = source == 12 ? 24 : wav.length - 36;
            var duplicate = Arrays.copyOf(wav, wav.length + length);
            System.arraycopy(wav, source, duplicate, wav.length, length);
            ByteBuffer.wrap(duplicate).order(ByteOrder.LITTLE_ENDIAN).putInt(4, duplicate.length - 8);
            reject(duplicate, AudioFailure.Reason.INVALID);
        }
    }
    @Test void acceptsRealDemoMp3ButRejectsTruncatedFramesFakeId3AndOversizedResponses() {
        byte[] demo = AudioFixtures.mp3(); assertThatCode(() -> AudioFormats.mp3(demo)).doesNotThrowAnyException();
        for (byte[] bytes : new byte[][]{null, "ID3-not-real-audio-xxxxxxxx".getBytes(), Arrays.copyOf(demo, demo.length - 1), new byte[AudioFormats.MAX_BYTES + 1]}) {
            assertThatThrownBy(() -> AudioFormats.mp3(bytes)).isInstanceOf(IllegalArgumentException.class);
        }
    }
    private void reject(byte[] bytes, AudioFailure.Reason reason) {
        assertThatThrownBy(() -> AudioFormats.wav(bytes)).isInstanceOfSatisfying(AudioFailure.class, value -> assertThat(value.reason()).isEqualTo(reason));
    }
}
