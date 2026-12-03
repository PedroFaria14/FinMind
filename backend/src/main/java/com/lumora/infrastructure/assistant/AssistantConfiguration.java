package com.lumora.infrastructure.assistant;

import java.time.Clock;
import java.time.Duration;
import com.lumora.adapters.out.ai.*;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.finance.FinanceService;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.AssistantCommand.Mode;
import org.springframework.ai.openai.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AssistantSettings.class, GeminiSettings.class})
public class AssistantConfiguration {
    @Bean(destroyMethod = "close")
    BoundedAssistantInterpreter assistantInterpreter(AssistantSettings settings, GeminiSettings gemini) {
        AssistantInterpreter delegate;
        if (settings.mode() == Mode.MOCK) delegate = new MockAssistantInterpreter();
        else if (settings.mode() == Mode.GEMINI) {
            delegate = new OpenAiAssistantInterpreter(new GeminiChatModel(
                    new GeminiHttpClient(gemini.apiKey(), Duration.ofMillis(settings.timeoutMillis())), gemini.model()));
        }
        else {
            if (settings.apiKey() == null || settings.apiKey().isBlank() || settings.model() == null || settings.model().isBlank()) {
                throw new IllegalStateException("OPENAI_API_KEY and OPENAI_MODEL are required in OPENAI mode");
            }
            var model = OpenAiChatModel.builder()
                    .options(OpenAiChatOptions.builder().apiKey(settings.apiKey()).model(settings.model()).temperature(0.0).maxTokens(512)
                            .maxRetries(0).timeout(Duration.ofMillis(settings.timeoutMillis())).parallelToolCalls(false).store(false).build())
                    .httpClientBuilderCustomizer(ProviderHttpTransport.chat(Duration.ofMillis(settings.timeoutMillis()))).build();
            delegate = new OpenAiAssistantInterpreter(model);
        }
        return new BoundedAssistantInterpreter(delegate, settings.concurrency(), settings.timeoutMillis());
    }
    @Bean
    AssistantService assistantService(FinanceService finance, FinanceUnitOfWork unit, AssistantStore store,
                                      AssistantInterpreter interpreter, Clock clock, AssistantSettings settings) {
        return new AssistantService(finance, unit, store, interpreter, clock, settings.mode());
    }
}
