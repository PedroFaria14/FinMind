package com.lumora.infrastructure.assistant;

import java.util.concurrent.*;
import com.lumora.domain.assistant.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class BoundedAssistantInterpreterTest {
    @Test
    void timesOutWithoutUnboundedWorkerCreation() {
        try (var bounded = new BoundedAssistantInterpreter(message -> {
            try { Thread.sleep(1000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            return AssistantIntent.clarify();
        }, 1, 20)) {
            assertThatThrownBy(() -> bounded.interpret("test"))
                    .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.PROVIDER_UNAVAILABLE));
        }
    }
    @Test
    void rejectsParallelCapacityRatherThanQueueingUnlimitedCalls() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        try (var bounded = new BoundedAssistantInterpreter(message -> {
            entered.countDown(); try { release.await(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            return AssistantIntent.clarify();
        }, 1, 5000); var client = Executors.newSingleThreadExecutor()) {
            var running = client.submit(() -> bounded.interpret("first"));
            try {
                assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> bounded.interpret("second"))
                        .isInstanceOfSatisfying(AssistantFailure.class, failure -> assertThat(failure.reason()).isEqualTo(AssistantFailure.Reason.RATE_LIMITED));
            } finally { release.countDown(); }
            assertThat(running.get(2, TimeUnit.SECONDS)).isNotNull();
        }
    }
    @Test
    void realModeRequiresExplicitCredentialsAndModelBeforeBuildingAnyClient() {
        var settings = new AssistantSettings(AssistantCommand.Mode.OPENAI, "", "", 10, 2, 15000);
        assertThatThrownBy(() -> new AssistantConfiguration().assistantInterpreter(settings, null)).isInstanceOf(IllegalStateException.class);
    }
}
