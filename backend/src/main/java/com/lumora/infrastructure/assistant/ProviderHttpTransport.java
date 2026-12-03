package com.lumora.infrastructure.assistant;

import java.io.IOException;
import java.time.Duration;
import com.lumora.adapters.out.ai.ChatResponseGuard;
import com.lumora.infrastructure.audio.AudioResponseLimit;
import okhttp3.*;
import okio.BufferedSink;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;

/** Shared transport policy for the optional provider; never retries a sent POST body. */
public final class ProviderHttpTransport {
    private ProviderHttpTransport() {}

    public static OpenAiHttpClientBuilderCustomizer chat(Duration timeout) {
        return builder -> {
            builder.timeout(timeout).interceptor(new SingleAttemptRequest()).interceptor(new ChatResponseGuard())
                    .interceptor(new AudioResponseLimit()).interceptor(new ProviderErrorHandler());
        };
    }

    public static OpenAiHttpClientBuilderCustomizer audio(Duration timeout) {
        return builder -> builder.timeout(timeout).interceptor(new SingleAttemptRequest())
                .interceptor(new AudioResponseLimit()).interceptor(new ProviderErrorHandler());
    }

    private static final class SingleAttemptRequest implements Interceptor {
        @Override public Response intercept(Chain chain) throws IOException {
            var request = chain.request(); var original = request.body();
            if (original == null) return chain.proceed(request);
            // SDK maxRetries(0) does not stop OkHttp follow-ups (408/503/redirects).
            // A one-shot body prevents their replay, including JSON and multipart POSTs.
            var once = new RequestBody() {
                @Override public MediaType contentType() { return original.contentType(); }
                @Override public long contentLength() throws IOException { return original.contentLength(); }
                @Override public boolean isOneShot() { return true; }
                @Override public boolean isDuplex() { return original.isDuplex(); }
                @Override public void writeTo(BufferedSink sink) throws IOException { original.writeTo(sink); }
            };
            return chain.proceed(request.newBuilder().method(request.method(), once).build());
        }
    }
}
