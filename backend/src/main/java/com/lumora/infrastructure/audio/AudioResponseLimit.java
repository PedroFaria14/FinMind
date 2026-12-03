package com.lumora.infrastructure.audio;

import java.io.*;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.domain.audio.AudioFormats;

/** Bounds response allocation before the SDK can buffer an external body in memory. */
public final class AudioResponseLimit implements okhttp3.Interceptor {
    @Override public okhttp3.Response intercept(okhttp3.Interceptor.Chain chain) throws IOException {
        var response = chain.proceed(chain.request()); var body = response.body();
        if (body == null) return response;
        if (body.contentLength() > AudioFormats.MAX_BYTES) {
            response.close(); throw invalid();
        }
        var source = okio.Okio.buffer(new okio.ForwardingSource(body.source()) {
            private long count;
            @Override public long read(okio.Buffer sink, long byteCount) throws IOException {
                long size = super.read(sink, Math.min(byteCount, AudioFormats.MAX_BYTES - count + 1));
                if (size > 0 && (count += size) > AudioFormats.MAX_BYTES) { response.close(); throw invalid(); }
                return size;
            }
        });
        return response.newBuilder().body(new okhttp3.ResponseBody() {
            @Override public okhttp3.MediaType contentType() { return body.contentType(); }
            @Override public long contentLength() { return body.contentLength(); }
            @Override public okio.BufferedSource source() { return source; }
        }).build();
    }
    private static AssistantFailure invalid() { return new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE); }
}
