package com.lumora.infrastructure.audio;

import java.io.*;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.domain.audio.AudioFormats;
import org.springframework.http.*;
import org.springframework.http.client.*;

/** Bounds response allocation before the SDK can buffer an external body in memory. */
public final class AudioResponseLimit implements ClientHttpRequestInterceptor {
    @Override public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
        var response = execution.execute(request, body);
        if (response.getHeaders().getContentLength() > AudioFormats.MAX_BYTES) {
            response.close(); throw invalid();
        }
        return new ClientHttpResponse() {
            private InputStream stream;
            @Override public HttpStatusCode getStatusCode() throws IOException { return response.getStatusCode(); }
            @Override public String getStatusText() throws IOException { return response.getStatusText(); }
            @Override public HttpHeaders getHeaders() { return response.getHeaders(); }
            @Override public void close() { response.close(); }
            @Override public InputStream getBody() throws IOException {
                if (stream == null) stream = new FilterInputStream(response.getBody()) {
                    private int count;
                    private void added(int size) { if (size > 0 && (count += size) > AudioFormats.MAX_BYTES) throw invalid(); }
                    @Override public int read() throws IOException { int value = in.read(); if (value >= 0) added(1); return value; }
                    @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                        int size = in.read(bytes, offset, Math.min(length, AudioFormats.MAX_BYTES - count + 1)); added(size); return size;
                    }
                };
                return stream;
            }
        };
    }
    private static AssistantFailure invalid() { return new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE); }
}
