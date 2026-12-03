package com.lumora;

import java.time.Instant;
import java.util.UUID;
import com.lumora.application.finance.FinanceService;
import com.lumora.domain.assistant.*;
import com.lumora.domain.finance.TransactionType;
import com.lumora.infrastructure.assistant.BoundedAssistantInterpreter;
import com.lumora.infrastructure.audio.BoundedAudioProvider;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** GEMINI configuration + real PostgreSQL/HTTP boundaries, with all external operations stubbed. */
@Testcontainers @ActiveProfiles("test")
@SpringBootTest(properties = {"lumora.assistant.mode=GEMINI", "lumora.gemini.api-key=fictional-test-only"})
@AutoConfigureMockMvc
class GeminiHttpIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(TestImages.POSTGRES);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl); registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword); registry.add("lumora.security.jwt.secret-base64", () -> TestKeys.JWT_SECRET);
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired FinanceService finance; @Autowired ObjectMapper json;
    @MockitoSpyBean BoundedAssistantInterpreter interpreter;
    @MockitoSpyBean BoundedAudioProvider audio;
    @BeforeEach void fixturesNeverCallTheCloud() {
        doReturn(AssistantIntent.clarify()).when(interpreter).interpret(anyString());
        doReturn("Gastei 45 reais hoje").when(audio).transcribe(any());
        doReturn(speechWav()).when(audio).speak(anyString());
    }
    @Test void consentAppliesToGeminiBeforeEitherExternalOperationAndHistoryNamesItTruthfully() throws Exception {
        var owner = owner();
        request(owner, get("/api/assistant/history")).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("GEMINI"))
                .andExpect(jsonPath("$.providerConsentRequired").value(true)).andExpect(jsonPath("$.audio.simulated").value(false));
        request(owner, post("/api/assistant/chat").contentType("application/json").content("{\"message\":\"Saldo\",\"timeZone\":\"UTC\"}"))
                .andExpect(status().isBadRequest()); verify(interpreter, never()).interpret(anyString());
        request(owner, multipart("/api/assistant/transcriptions").file(new MockMultipartFile("audio", AudioFixtures.wav(16000))))
                .andExpect(status().isBadRequest()); verify(audio, never()).transcribe(any());
        request(owner, multipart("/api/assistant/transcriptions").file(new MockMultipartFile("audio", AudioFixtures.wav(16000))).param("providerConsent", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("GEMINI")).andExpect(jsonPath("$.simulated").value(false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lumora.assistant_commands WHERE user_id=?", Long.class, owner)).isZero();
    }
    @Test void proposalStillNeedsIdempotentConfirmationAndSpeechIsOwnedBoundedWav() throws Exception {
        var owner = owner(); var other = owner();
        var wallet = finance.createWallet(owner, "Principal"); var income = finance.createCategory(owner, "Receita", TransactionType.INCOME);
        var expense = finance.createCategory(owner, "Food", TransactionType.EXPENSE);
        finance.post(owner, UUID.randomUUID(), wallet.id(), income.id(), TransactionType.INCOME, "100.00", Instant.now(), "");
        doReturn(new AssistantIntent(AssistantIntent.Action.PROPOSE_EXPENSE, "45.00", "Food", "TODAY", null, null)).when(interpreter).interpret(anyString());
        String body = json.writeValueAsString(java.util.Map.of("message", "Gastei 45 hoje", "timeZone", "UTC", "walletId", wallet.id(), "categoryId", expense.id(), "providerConsent", true));
        var reply = request(owner, post("/api/assistant/chat").contentType("application/json").content(body)).andExpect(status().isOk()).andReturn();
        var command = json.readTree(reply.getResponse().getContentAsString()); String id = command.get("commandId").asText();
        assertThat(command.get("mode").asText()).isEqualTo("GEMINI"); assertThat(finance.wallet(owner, wallet.id()).balance().decimal()).isEqualTo("100.00");
        var confirmed = request(owner, post("/api/assistant/commands/" + id + "/confirm")).andExpect(status().isOk()).andReturn();
        var replay = request(owner, post("/api/assistant/commands/" + id + "/confirm")).andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(confirmed.getResponse().getContentAsString()).get("transactionId")).isEqualTo(json.readTree(replay.getResponse().getContentAsString()).get("transactionId"));
        assertThat(finance.wallet(owner, wallet.id()).balance().decimal()).isEqualTo("55.00");
        String speech = "{\"commandId\":\"" + id + "\",\"providerConsent\":true}";
        request(owner, post("/api/assistant/speech").contentType("application/json").content(speech)).andExpect(status().isOk())
                .andExpect(content().contentType("audio/wav")).andExpect(content().bytes(speechWav()))
                .andExpect(header().string("X-Assistant-Mode", "GEMINI")).andExpect(header().string("X-Audio-Simulated", "false"));
        request(other, post("/api/assistant/speech").contentType("application/json").content(speech)).andExpect(status().isNotFound());
    }
    private UUID owner() { var id = UUID.randomUUID(); jdbc.update("INSERT INTO lumora.users VALUES (?,?,?,'USER',now())", id, id + "@example.com", "fixture-only"); return id; }
    private ResultActions request(UUID owner, org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mvc.perform(request.with(jwt().jwt(value -> value.subject(owner.toString())).authorities(new SimpleGrantedAuthority("ROLE_USER"))));
    }
    private byte[] speechWav() {
        var wav = AudioFixtures.wav(24000); java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(24, 24000).putInt(28, 48000); return wav;
    }
}
