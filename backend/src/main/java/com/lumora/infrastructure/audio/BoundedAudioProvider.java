package com.lumora.infrastructure.audio;

import java.util.concurrent.*;
import com.lumora.application.port.out.AudioProvider;
import com.lumora.domain.assistant.AssistantFailure;
import org.slf4j.MDC;

/** Separate bounded audio capacity, no queue, no automatic retries. */
public final class BoundedAudioProvider implements AudioProvider, AutoCloseable {
    private final AudioProvider delegate;
    private final ExecutorService workers;
    private final long timeoutMillis;
    public BoundedAudioProvider(AudioProvider delegate, int concurrency, long timeoutMillis) {
        this.delegate = delegate; this.timeoutMillis = timeoutMillis;
        workers = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.SECONDS, new SynchronousQueue<>(),
                Thread.ofPlatform().daemon().name("assistant-audio-", 0).factory(), new ThreadPoolExecutor.AbortPolicy());
    }
    @Override public boolean transcriptionAvailable() { return delegate.transcriptionAvailable(); }
    @Override public boolean speechAvailable() { return delegate.speechAvailable(); }
    @Override public String transcribe(byte[] wav) { return execute(() -> delegate.transcribe(wav)); }
    @Override public byte[] speak(String text) { return execute(() -> delegate.speak(text)); }
    private <T> T execute(Callable<T> operation) {
        Future<T> result; var context = MDC.getCopyOfContextMap();
        try {
            result = workers.submit(() -> {
                if (context != null) MDC.setContextMap(context);
                try { return operation.call(); } finally { MDC.clear(); }
            });
        } catch (RejectedExecutionException exception) { throw AssistantFailure.limited(1); }
        try { return result.get(timeoutMillis, TimeUnit.MILLISECONDS); }
        catch (InterruptedException exception) {
            result.cancel(true); Thread.currentThread().interrupt(); throw unavailable();
        } catch (TimeoutException exception) {
            result.cancel(true); throw unavailable();
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof AssistantFailure failure) throw failure;
            throw new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE);
        }
    }
    private static AssistantFailure unavailable() { return new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE); }
    @Override public void close() { workers.shutdownNow(); }
}
