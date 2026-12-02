package com.lumora;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {"lumora.assistant.mode=MOCK", "lumora.security.rate-limit.login-attempts=2",
        "lumora.security.rate-limit.register-attempts=2"})
@AutoConfigureMockMvc
class RateLimitIT {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(TestImages.POSTGRES);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("lumora.security.jwt.secret-base64", () -> TestKeys.JWT_SECRET);
    }

    @Autowired MockMvc mvc;

    @Test
    void blocksLoginAttemptsAndCannotBeBypassedWithForwardedHeaders() throws Exception {
        for (int index = 0; index < 2; index++) {
            mvc.perform(post("/api/auth/login").with(request -> { request.setRemoteAddr("192.0.2.10"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"unknown@example.com\",\"password\":\"wrong-test-password\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(request -> { request.setRemoteAddr("192.0.2.10"); return request; })
                        .header("X-Forwarded-For", "198.51.100.50").header("Accept-Language", "en")
                        .header("X-Correlation-ID", "rate-limit-request")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("X-Correlation-ID", "rate-limit-request"))
                .andExpect(jsonPath("$.code").value("AUTH_RATE_LIMITED"))
                .andExpect(jsonPath("$.detail").value("Too many attempts. Please wait before trying again."));
        mvc.perform(post("/api/auth/login").with(request -> { request.setRemoteAddr("192.0.2.11"); return request; })
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void registrationValidationFailuresAlsoConsumeQuota() throws Exception {
        for (int index = 0; index < 2; index++) {
            mvc.perform(post("/api/auth/register").with(request -> { request.setRemoteAddr("192.0.2.20"); return request; })
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/auth/register").with(request -> { request.setRemoteAddr("192.0.2.20"); return request; })
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests());
    }
}
