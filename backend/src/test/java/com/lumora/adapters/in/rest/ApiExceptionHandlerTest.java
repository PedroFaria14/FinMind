package com.lumora.adapters.in.rest;

import com.lumora.infrastructure.config.WebConfiguration;
import com.lumora.infrastructure.config.CorrelationIdFilter;
import org.slf4j.MDC;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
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

    @ParameterizedTest
    @ValueSource(strings = {"57P01", "57P02", "57P03", "08000", "08001", "08003", "08006", "08007", "08P01"})
    void wrappedJpaConnectionFailuresUseTheOwnedRouteDatabaseCode(String state) throws Exception {
        var routes = java.util.Map.of("/api/assistant/test-jpa-failure", "ASSISTANT_DATABASE_UNAVAILABLE",
                "/api/wallets/test-jpa-failure", "FINANCE_DATABASE_UNAVAILABLE", "/api/auth/test-jpa-failure", "AUTH_DATABASE_UNAVAILABLE");
        for (var route : routes.entrySet()) {
            mvc.perform(get(route.getKey()).param("state", state).header("Accept-Language", "en")
                            .header("X-Correlation-ID", "jpa-outage-probe"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value(route.getValue()))
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.type").value("about:blank"))
                    .andExpect(header().string("X-Correlation-ID", "jpa-outage-probe"))
                    .andExpect(content().string(not(containsString("database-password"))))
                    .andExpect(content().string(not(containsString("private-sql-marker"))))
                    .andExpect(content().string(not(containsString("select secret"))));
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"23505", "42601", "28000", "57014", "XX000", "08", "57P04"})
    void wrappedJpaErrorsWithoutAConnectivityStateRemainInternalErrors(String state) throws Exception {
        var request = get("/api/assistant/test-jpa-failure");
        if (state != null) request.param("state", state);
        mvc.perform(request).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(content().string(not(containsString("database-password"))))
                .andExpect(content().string(not(containsString("select secret"))));
    }

    @Test
    void aJpaFailureWithoutSqlCauseCannotBeMisclassifiedByItsMessage() throws Exception {
        mvc.perform(get("/api/assistant/test-jpa-no-sql"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(content().string(not(containsString("database-password"))));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void jdbcTransactionFailureWithoutStateIsAResourceFailure(String state) throws Exception {
        var request = get("/api/assistant/test-jpa-transaction");
        if (state != null) request.param("state", state);
        mvc.perform(request).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ASSISTANT_DATABASE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("database-password"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"23505", "42601", "28000", "57014", "XX000"})
    void transactionFailureWithKnownNonConnectionSqlStateRemains500(String state) throws Exception {
        mvc.perform(get("/api/assistant/test-jpa-transaction").param("state", state))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").doesNotExist());
    }

    // Test-only controller; no diagnostic failure endpoint is shipped in production.
    @RestController
    static class ProbeController {
        @GetMapping({"/api/assistant/test-jpa-failure", "/api/wallets/test-jpa-failure", "/api/auth/test-jpa-failure"})
        String wrappedJpaFailure(@org.springframework.web.bind.annotation.RequestParam(required = false) String state) {
            var sql = new java.sql.SQLException("57P01 database-password", state);
            throw new org.springframework.orm.jpa.JpaSystemException(
                    new org.hibernate.exception.GenericJDBCException("private-sql-marker", sql, "select secret"));
        }

        @GetMapping("/api/assistant/test-jpa-no-sql")
        String jpaWithoutSqlCause() {
            throw new org.springframework.orm.jpa.JpaSystemException(new IllegalStateException("57P01 database-password"));
        }

        @GetMapping("/api/assistant/test-jpa-transaction")
        String jdbcTransactionFailure(@org.springframework.web.bind.annotation.RequestParam(required = false) String state) {
            throw new org.springframework.orm.jpa.JpaSystemException(new org.hibernate.TransactionException(
                    "private-transaction-marker", new java.sql.SQLException("database-password", state)));
        }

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
