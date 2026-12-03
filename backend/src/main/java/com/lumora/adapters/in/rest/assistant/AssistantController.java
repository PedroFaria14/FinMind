package com.lumora.adapters.in.rest.assistant;

import java.time.*;
import java.util.UUID;
import com.lumora.adapters.in.rest.ApiProblemFactory;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.auth.AuthService;
import com.lumora.application.finance.PageRequest;
import com.lumora.application.audio.AudioService;
import com.lumora.application.port.out.SpeechSources;
import com.lumora.domain.assistant.AssistantCommand;
import com.lumora.infrastructure.assistant.AssistantThrottle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.slf4j.MDC;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import static com.lumora.adapters.in.rest.assistant.AssistantViews.*;

@RestController
public class AssistantController {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AssistantController.class);
    private final AssistantService assistant;
    private final AuthService auth;
    private final AssistantThrottle throttle;
    private final ApiProblemFactory messages;
    private final Clock clock;
    private final AudioService audio;
    private final SpeechSources speech;
    public AssistantController(AssistantService assistant, AuthService auth, AssistantThrottle throttle, ApiProblemFactory messages, Clock clock, AudioService audio, SpeechSources speech) {
        this.assistant = assistant; this.auth = auth; this.throttle = throttle; this.messages = messages; this.clock = clock;
        this.audio = audio; this.speech = speech;
    }

    @PostMapping("/api/assistant/chat")
    CommandView chat(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChatInput input) {
        UUID owner = owner(jwt); throttle.check(owner);
        long started = System.nanoTime();
        try {
            var result = assistant.chat(owner, new AssistantService.Input(input.message(), input.timeZone(), input.walletId(),
                    input.categoryId(), input.referenceDate(), input.providerConsent()));
            LOG.info("Assistant command processed [mode={}, intent={}, status={}, durationMs={}]", assistant.mode(), result.command().intent(),
                    result.command().status(), java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
            return view(owner, result, true);
        } catch (RuntimeException exception) {
            LOG.info("Assistant request failed [mode={}, durationMs={}]", assistant.mode(), java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
            throw exception;
        }
    }
    @PostMapping("/api/assistant/commands/{id}/confirm")
    CommandView confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                        @RequestBody(required = false) ConfirmationInput ignored) {
        String correlation = MDC.get("correlationId");
        UUID owner = owner(jwt);
        return view(owner, assistant.confirm(owner, id, correlation == null ? UUID.randomUUID().toString() : correlation), true);
    }
    @GetMapping("/api/assistant/history")
    HistoryView history(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
        UUID owner = owner(jwt); var result = assistant.history(owner, new PageRequest(page, size));
        return new HistoryView(result.items().stream().map(command -> view(owner, new AssistantService.Result(command, null), false)).toList(),
                result.pagination(), assistant.mode(), assistant.mode() != AssistantCommand.Mode.MOCK,
                new AudioCapabilities(audio.transcriptionAvailable(), audio.speechAvailable(), assistant.mode() == AssistantCommand.Mode.MOCK));
    }
    private UUID owner(Jwt jwt) { return auth.currentUser(UUID.fromString(jwt.getSubject())).id(); }
    private CommandView view(UUID owner, AssistantService.Result result, boolean cache) {
        var command = result.command(); var status = command.effectiveStatus(clock.instant());
        String key = status == AssistantCommand.Status.EXPIRED ? "assistant.expired" : command.messageKey();
        String message = messages.message(key, LocaleContextHolder.getLocale());
        boolean sameProvider = command.mode() == assistant.mode();
        if (cache && sameProvider && audio.speechAvailable()) speech.put(owner, command.id(), status, message);
        return new CommandView(command.id(), status, command.intent(), command.mode(), command.timeZone(),
                message, command.createdAt(), command.expiresAt(), command.transactionId(),
                ProposalView.from(command.proposal()), DataView.from(result.data()), sameProvider && audio.speechAvailable() && speech.find(owner, command.id(), status).isPresent());
    }
    public record ChatInput(@NotBlank @Size(max = 2000) String message, @NotBlank @Size(max = 80) String timeZone,
                            UUID walletId, UUID categoryId, LocalDate referenceDate, boolean providerConsent) {
        @Override public String toString() { return "ChatInput[redacted]"; }
    }
    public record ConfirmationInput() {}
}
