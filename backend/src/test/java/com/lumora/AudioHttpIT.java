package com.lumora;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumora.application.auth.AuthService;
import jakarta.servlet.MultipartConfigElement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

/** Actual servlet multipart parser and JWT authentication, not MockMvc's pre-parsed multipart. */
@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "lumora.assistant.mode=MOCK")
class AudioHttpIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(TestImages.POSTGRES);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl); registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword); registry.add("lumora.security.jwt.secret-base64", () -> TestKeys.JWT_SECRET);
    }
    @LocalServerPort int port;
    @Autowired AuthService auth;
    @Autowired ObjectMapper mapper;
    @Autowired MultipartConfigElement multipart;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Test void validUploadUsesRealMultipartParserAndKeepsPartsBelowMemoryThreshold() throws Exception {
        assertThat(multipart.getMaxFileSize()).isEqualTo(2_000_000);
        assertThat(multipart.getMaxRequestSize()).isEqualTo(2_100_000);
        assertThat(multipart.getFileSizeThreshold()).isGreaterThanOrEqualTo((int) multipart.getMaxRequestSize());
        var response = upload(AudioFixtures.wav(16000), token());
        assertThat(response.statusCode()).isEqualTo(200);
        var json = mapper.readTree(response.body()); assertThat(json.get("simulated").asBoolean()).isTrue();
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }
    @Test void fileLimitAndWholeRequestLimitReturnCataloged413BeforeController() throws Exception {
        String token = token();
        for (int size : new int[]{2_000_001, 2_100_001}) {
            var response = upload(new byte[size], token);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
            assertThat(mapper.readTree(response.body()).get("code").asText()).isEqualTo("ASSISTANT_AUDIO_TOO_LARGE");
            assertThat(response.headers().firstValue("X-Correlation-ID")).isPresent();
        }
    }
    @Test void absentAndMalformedPartsReturnFieldValidationErrors() throws Exception {
        String token = token();
        for (String body : new String[]{"--fixture--\r\n", "--fixture\r\nnot valid headers\r\n"}) {
            var response = send(body.getBytes(StandardCharsets.UTF_8), token);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
            var json = mapper.readTree(response.body()); assertThat(json.get("code").asText()).isEqualTo("VALIDATION_ERROR");
            assertThat(json.get("details").get(0).get("field").asText()).isEqualTo("audio");
        }
    }
    private HttpResponse<String> upload(byte[] audio, String token) throws Exception {
        var body = new ByteArrayOutputStream();
        body.write("--fixture\r\nContent-Disposition: form-data; name=\"audio\"; filename=\"recording.wav\"\r\nContent-Type: audio/wav\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        body.write(audio); body.write("\r\n--fixture--\r\n".getBytes(StandardCharsets.UTF_8));
        return send(body.toByteArray(), token);
    }
    private HttpResponse<String> send(byte[] body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/assistant/transcriptions"))
                .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=fixture").POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
    private String token() {
        String email = UUID.randomUUID() + "@example.com", password = "test-only-audio-password";
        auth.register(email, password); return auth.login(email, password).accessToken();
    }
}
