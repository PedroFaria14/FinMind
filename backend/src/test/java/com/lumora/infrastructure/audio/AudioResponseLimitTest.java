package com.lumora.infrastructure.audio;

import java.util.concurrent.atomic.AtomicBoolean;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.domain.audio.AudioFormats;
import okhttp3.*;
import okio.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AudioResponseLimitTest {
    @Test
    void declaredOversizeIsRejectedAndClosedBeforeReading() throws Exception {
        var closed = new AtomicBoolean();
        var chain = response(new byte[0], AudioFormats.MAX_BYTES + 1L, closed);
        assertThatThrownBy(() -> new AudioResponseLimit().intercept(chain))
                .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE));
        assertThat(closed).isTrue();
    }

    @Test
    void unknownLengthCannotBypassStreamingLimitAndClosesTheResponse() throws Exception {
        var closed = new AtomicBoolean();
        var chain = response(new byte[AudioFormats.MAX_BYTES + 1], -1, closed);
        try (var bounded = new AudioResponseLimit().intercept(chain)) {
            assertThatThrownBy(() -> bounded.body().bytes())
                    .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.INVALID_RESPONSE));
            assertThat(closed).isTrue();
        }
    }

    @Test
    void exactLimitIsAcceptedWithoutChangingTheBody() throws Exception {
        var closed = new AtomicBoolean(); byte[] bytes = new byte[AudioFormats.MAX_BYTES]; bytes[bytes.length - 1] = 42;
        try (var bounded = new AudioResponseLimit().intercept(response(bytes, -1, closed))) {
            assertThat(bounded.body().bytes()).isEqualTo(bytes);
        }
        assertThat(closed).isTrue();
    }

    private Interceptor.Chain response(byte[] bytes, long length, AtomicBoolean closed) throws Exception {
        var request = new Request.Builder().url("https://in-process.invalid").build();
        var source = Okio.buffer(new ForwardingSource(new Buffer().write(bytes)) {
            @Override public void close() throws java.io.IOException { closed.set(true); super.close(); }
        });
        var body = new ResponseBody() {
            @Override public MediaType contentType() { return MediaType.get("application/octet-stream"); }
            @Override public long contentLength() { return length; }
            @Override public BufferedSource source() { return source; }
        };
        var chain = mock(Interceptor.Chain.class);
        when(chain.request()).thenReturn(request);
        when(chain.proceed(request)).thenReturn(new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture").body(body).build());
        return chain;
    }
}
