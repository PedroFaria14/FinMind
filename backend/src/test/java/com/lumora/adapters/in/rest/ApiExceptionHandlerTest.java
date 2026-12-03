package com.lumora.adapters.in.rest;

import com.lumora.infrastructure.config.WebConfiguration;
import com.lumora.infrastructure.config.CorrelationIdFilter;
import org.slf4j.MDC;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import com.lumora.infrastructure.security.AuthRateLimitFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("test")
@WebMvcTest(controllers = ApiExceptionHandlerTest.ProbeController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = AuthRateLimitFilter.class))
@Import({ApiExceptionHandler.class, ApiProblemFactory.class, WebConfiguration.class, CorrelationIdFilter.class,
        ApiExceptionHandlerTest.MvcOnlySecurity.class,
        ApiExceptionHandlerTest.ProbeController.class})
class ApiExceptionHandlerTest {

    @TestConfiguration(proxyBeanMethods = false)
    @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
    static class MvcOnlySecurity {
        @Bean
        SecurityFilterChain mvcTestChain(HttpSecurity http) throws Exception {
            return http.csrf(csrf -> csrf.disable()).authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }
    }

    @Autowired
    MockMvc mvc;

    @Test
    void returnsPortugueseProblemWithoutLeakingInternalDetails() throws Exception {
        mvc.perform(get("/test/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Erro interno"))
                .andExpect(jsonPath("$.instance").value("/test/failure"))
                .andExpect(content().string(not(containsString("database-password"))));
    }

    @Test
    void respectsEnglishAcceptLanguage() throws Exception {
        mvc.perform(get("/test/failure").header(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Internal server error"));
    }

    @Test
    void fallsBackToPortugueseForUnsupportedLanguage() throws Exception {
        mvc.perform(get("/test/failure").header(HttpHeaders.ACCEPT_LANGUAGE, "fr"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Erro interno"));
    }

    @Test
    void preservesNotFoundStatus() throws Exception {
        mvc.perform(get("/api/not-implemented"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void preservesMethodNotAllowedAndAllowHeader() throws Exception {
        mvc.perform(post("/test/failure"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("GET")))
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void propagatesSafeCorrelationIdAndClearsLoggingContext() throws Exception {
        mvc.perform(get("/test/failure").header("X-Correlation-ID", "phase1-request-123"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("X-Correlation-ID", "phase1-request-123"));
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void replacesInvalidCorrelationId() throws Exception {
        String received = "x".repeat(65);
        var result = mvc.perform(get("/test/failure").header("X-Correlation-ID", received))
                .andExpect(status().isInternalServerError())
                .andReturn();
        assertThat(result.getResponse().getHeader("X-Correlation-ID"))
                .isNotEqualTo(received)
                .matches("[0-9a-f-]{36}");
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void classifiesDatabaseConnectivityFailureAsUnavailableWithoutExposingDetails() throws Exception {
        mvc.perform(get("/test/database-failure"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH_DATABASE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("database-password"))));
    }

    @Test
    void financeRoutesDoNotReturnAnAuthenticationDatabaseCode() throws Exception {
        mvc.perform(get("/api/wallets/test-failure").header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FINANCE_DATABASE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("database-password"))));
    }

    // Test-only controller; no diagnostic failure endpoint is shipped in production.
    @RestController
    static class ProbeController {
        @GetMapping("/test/failure")
        String fail() {
            throw new IllegalStateException("database-password must never reach the client");
        }

        @GetMapping("/test/database-failure")
        String databaseFailure() {
            throw new org.springframework.transaction.CannotCreateTransactionException("database-password");
        }

        @GetMapping("/api/wallets/test-failure")
        String financeDatabaseFailure() {
            throw new org.springframework.transaction.CannotCreateTransactionException("database-password");
        }
    }
}
