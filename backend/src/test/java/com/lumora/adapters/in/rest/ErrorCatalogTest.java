package com.lumora.adapters.in.rest;

import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import static org.assertj.core.api.Assertions.assertThat;

class ErrorCatalogTest {
    @Test
    void sdkPromptLoggingRemainsDisabledForPrivateFinancialInputs() throws Exception {
        try (var resource = getClass().getResourceAsStream("/application.yaml")) {
            Map<?, ?> document = new Yaml(new SafeConstructor(new LoaderOptions())).load(resource);
            var logging = (Map<?, ?>) document.get("logging"); var level = (Map<?, ?>) logging.get("level");
            assertThat(level.get("org.springframework.ai")).isEqualTo("OFF");
            assertThat(level.get("com.openai")).isEqualTo("OFF");
        }
    }

    @Test
    void everyPublishedCodeHasTheCatalogedStatusAndMessageKey() throws Exception {
        try (var resource = getClass().getResourceAsStream("/error-catalog.yaml")) {
            assertThat(resource).isNotNull();
            Map<?, ?> document = new Yaml(new SafeConstructor(new LoaderOptions())).load(resource);
            var errors = (Map<?, ?>) document.get("errors");
            assertThat(errors.keySet().stream().map(Object::toString).toList())
                    .containsExactlyInAnyOrderElementsOf(Arrays.stream(ApiError.values()).map(Enum::name).toList());
            for (ApiError error : ApiError.values()) {
                var entry = (Map<?, ?>) errors.get(error.name());
                assertThat(entry.get("httpStatus")).isEqualTo(error.status().value());
                assertThat(entry.get("messageKey")).isEqualTo(error.messageKey());
            }
        }
    }
}
