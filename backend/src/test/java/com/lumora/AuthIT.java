package com.lumora;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {"lumora.assistant.mode=MOCK", "lumora.security.rate-limit.login-attempts=1000",
        "lumora.security.rate-limit.register-attempts=1000"})
@AutoConfigureMockMvc
class AuthIT {
    private static final String PASSWORD = "local-test-password";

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
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    @Test
    void registersNormalizedEmailWithSaltedHashAndNoCredentialDisclosure() throws Exception {
        String email = uniqueEmail();
        var profile = register("  " + email.toUpperCase() + "  ");
        assertThat(profile.get("email").asText()).isEqualTo(email);
        assertThat(profile.get("role").asText()).isEqualTo("USER");
        assertThat(profile.size()).isEqualTo(4);
        String hash = jdbc.queryForObject("select password_hash from lumora.users where email = ?", String.class, email);
        assertThat(hash).startsWith("$2a$12$").doesNotContain(PASSWORD);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials(email, PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void loginAndMeUseStoredIdentityAndIgnoreClientSuppliedOwner() throws Exception {
        String first = uniqueEmail();
        String second = uniqueEmail();
        var firstProfile = register(first);
        var secondProfile = register(second);
        String firstToken = login(first);
        String secondToken = login(second);
        mvc.perform(get("/api/users/me").queryParam("userId", secondProfile.get("id").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstProfile.get("id").asText()))
                .andExpect(jsonPath("$.email").value(first))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + secondToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondProfile.get("id").asText()));
        mvc.perform(get("/api/users/" + secondProfile.get("id").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownEmailAndWrongPasswordHaveTheSamePublicFailure() throws Exception {
        String known = uniqueEmail();
        register(known);
        for (String email : List.of(known, uniqueEmail())) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(credentials(email, "wrong-test-password")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.detail").value("E-mail ou senha inválidos."))
                    .andExpect(content().string(not(containsString(email))));
        }
    }

    @Test
    void rejectsUnknownFieldsWeakPasswordsAndInvalidEmailWithFieldDetails() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("body"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("not-an-email", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[*].field", hasItems("email", "password")))
                .andExpect(content().string(not(containsString("short"))));
        assertThat(jdbc.queryForObject("select count(*) from lumora.users where email = ?", Integer.class, email)).isZero();
    }

    @Test
    void rejectsPasswordsAboveTheUtf8ByteLimit() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(uniqueEmail(), "é".repeat(37))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("password"));
    }

    @Test
    void missingAndTamperedTokensFailClosedWithBearerChallengeAndCorrelationId() throws Exception {
        mvc.perform(get("/api/users/me").header("X-Correlation-ID", "auth-request-123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(header().string("X-Correlation-ID", "auth-request-123"))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
        String email = uniqueEmail();
        register(email);
        String token = login(email);
        String tampered = token.substring(0, token.lastIndexOf('.') + 1) + "A".repeat(43);
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validatesIssuerAudienceExpirySubjectAndRequiredClaims() throws Exception {
        UUID subject = UUID.fromString(register(uniqueEmail()).get("id").asText());
        Instant now = Instant.now();
        for (String badToken : List.of(
                signed(subject.toString(), "wrong-issuer", "lumora-web", now, now.plusSeconds(900), List.of("USER")),
                signed(subject.toString(), "lumora-api", "wrong-audience", now, now.plusSeconds(900), List.of("USER")),
                signed(subject.toString(), "lumora-api", "lumora-web", now.minusSeconds(1000), now.minusSeconds(100), List.of("USER")),
                signed(subject.toString(), "lumora-api", "lumora-web", now, null, List.of("USER")),
                signed(subject.toString(), "lumora-api", "lumora-web", now, now.plusSeconds(1800), List.of("USER")),
                signed("not-a-uuid", "lumora-api", "lumora-web", now, now.plusSeconds(900), List.of("USER")),
                signed(subject.toString(), "lumora-api", "lumora-web", now, now.plusSeconds(900), 123))) {
            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + badToken))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
        }
    }

    @Test
    void validTokenWithoutUserRoleIsForbiddenAndMessagesAreLocalizedBeforeMvc() throws Exception {
        String token = signed(UUID.randomUUID().toString(), "lumora-api", "lumora-web", Instant.now(),
                Instant.now().plusSeconds(900), List.of());
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"))
                .andExpect(jsonPath("$.detail").value("You are not allowed to access this resource."));
    }

    @Test
    void concurrentRegistrationsYieldExactlyOneUser() throws Exception {
        String email = uniqueEmail();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> attempt = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test barrier timed out");
                return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD))).andReturn().getResponse().getStatus();
            };
            var first = executor.submit(attempt);
            var second = executor.submit(attempt);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
        assertThat(jdbc.queryForObject("select count(*) from lumora.users where email = ?", Integer.class, email)).isEqualTo(1);
    }

    @Test
    void rejectsUnsignedTokensOtherAlgorithmsAndQueryStringTokens() throws Exception {
        String email = uniqueEmail();
        var profile = register(email);
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("lumora-api").audience(List.of("lumora-web"))
                .subject(profile.get("id").asText()).issuedAt(now).notBefore(now).expiresAt(now.plusSeconds(900))
                .claim("roles", List.of("USER")).build();
        String unsigned = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "." +
                java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                        "{\"sub\":\"ignored\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".";
        var otherKey = new javax.crypto.spec.SecretKeySpec(java.util.Base64.getDecoder().decode(TestKeys.JWT_SECRET), "HmacSHA384");
        var otherEncoder = new NimbusJwtEncoder(new com.nimbusds.jose.jwk.source.ImmutableSecret<>(otherKey));
        String otherAlgorithm = otherEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS384).type("JWT").build(), claims)).getTokenValue();
        for (String token : List.of(unsigned, otherAlgorithm)) {
            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/users/me").queryParam("access_token", login(email)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenForAUserNoLongerPresentDoesNotProduceAProfile() throws Exception {
        String token = signed(UUID.randomUUID().toString(), "lumora-api", "lumora-web", Instant.now(),
                Instant.now().plusSeconds(900), List.of("USER"));
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
    }

    @Test
    void firewallRejectionsAlsoUseTheValidationContract() throws Exception {
        mvc.perform(post(java.net.URI.create("/api/auth//login")).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("nobody@example.com", PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("body"));
    }

    @Test
    void missingAudienceIsRejectedAsUnauthorizedRatherThanAnInternalError() throws Exception {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("lumora-api").subject(UUID.randomUUID().toString())
                .issuedAt(now).notBefore(now).expiresAt(now.plusSeconds(900))
                .claim("roles", List.of("USER")).build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims)).getTokenValue();
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    private JsonNode register(String email) throws Exception {
        var result = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    private String login(String email) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String signed(String subject, String issuer, String audience, Instant issued, Instant expires, Object roles) {
        var claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(subject)
                .issuedAt(issued).notBefore(issued).claim("roles", roles);
        if (expires != null) claims.expiresAt(expires);
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims.build()))
                .getTokenValue();
    }

    private String credentials(String email, String password) throws Exception {
        return mapper.writeValueAsString(java.util.Map.of("email", email, "password", password));
    }

    private static String uniqueEmail() { return UUID.randomUUID() + "@example.com"; }
}
