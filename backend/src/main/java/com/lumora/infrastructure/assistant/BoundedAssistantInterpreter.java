package com.lumora.infrastructure.assistant;

import java.util.concurrent.*;
import com.lumora.application.port.out.AssistantInterpreter;
import com.lumora.domain.assistant.*;
import org.slf4j.MDC;

/** Bounded workers and deadline; no unbounded queue or thread-per-timeout leak. */
public final class BoundedAssistantInterpreter implements AssistantInterpreter, AutoCloseable {
    private final AssistantInterpreter delegate;
    private final ExecutorService workers;
    private final long timeoutMillis;
    public BoundedAssistantInterpreter(AssistantInterpreter delegate, int concurrency, long timeoutMillis) {
        this.delegate = delegate; this.timeoutMillis = timeoutMillis;
        workers = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.SECONDS, new SynchronousQueue<>(),
                Thread.ofPlatform().daemon().name("assistant-model-", 0).factory(), new ThreadPoolExecutor.AbortPolicy());
    }
    @Override
    public AssistantIntent interpret(String message) {
        Future<AssistantIntent> result;
        var context = MDC.getCopyOfContextMap();
        try {
            result = workers.submit(() -> {
                if (context != null) MDC.setContextMap(context);
                try { return delegate.interpret(message); } finally { MDC.clear(); }
            });
        } catch (RejectedExecutionException exception) { throw AssistantFailure.limited(1); }
        try { return result.get(timeoutMillis, TimeUnit.MILLISECONDS); }
        catch (InterruptedException exception) {
            result.cancel(true); Thread.currentThread().interrupt(); throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
        } catch (TimeoutException exception) {
            result.cancel(true); throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof AssistantFailure failure) throw failure;
            throw new AssistantFailure(AssistantFailure.Reason.INVALID_RESPONSE);
        }
    }
    @Override public void close() { workers.shutdownNow(); }
}
