package com.lumora.infrastructure.assistant;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import com.lumora.adapters.out.ai.*;
import com.lumora.application.assistant.AssistantService;
import com.lumora.application.finance.FinanceService;
import com.lumora.application.port.out.*;
import com.lumora.domain.assistant.AssistantCommand.Mode;
import org.springframework.ai.openai.*;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AssistantSettings.class)
public class AssistantConfiguration {
    @Bean(destroyMethod = "close")
    BoundedAssistantInterpreter assistantInterpreter(AssistantSettings settings) {
        AssistantInterpreter delegate;
        if (settings.mode() == Mode.MOCK) delegate = new MockAssistantInterpreter();
        else {
            if (settings.apiKey() == null || settings.apiKey().isBlank() || settings.model() == null || settings.model().isBlank()) {
                throw new IllegalStateException("OPENAI_API_KEY and OPENAI_MODEL are required in OPENAI mode");
            }
            var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
            factory.setReadTimeout(Duration.ofSeconds(10));
            var api = OpenAiApi.builder().apiKey(settings.apiKey()).restClientBuilder(RestClient.builder().requestFactory(factory))
                    .responseErrorHandler(new ProviderErrorHandler()).build();
            var model = OpenAiChatModel.builder().openAiApi(api)
                    .toolCallingManager(new RestrictedToolCallingManager())
                    .defaultOptions(OpenAiChatOptions.builder().model(settings.model()).temperature(0.0).maxTokens(512)
                            .parallelToolCalls(false).store(false).build())
                    .retryTemplate(RetryTemplate.builder().maxAttempts(1).noBackoff().build()).build();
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
