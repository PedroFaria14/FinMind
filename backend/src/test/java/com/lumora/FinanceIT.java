package com.lumora;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumora.application.port.out.FinanceStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "lumora.assistant.mode=MOCK")
@AutoConfigureMockMvc
class FinanceIT {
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
    @MockitoSpyBean FinanceStore store;
    private static final String OCCURRED = "2026-12-01T12:00:00Z";

    @Test
    void recordsIncomeAndExpenseWithExactMoneyAndLabels() throws Exception {
        var user = user();
        var wallet = wallet(user);
        var income = category(user, "INCOME");
        var expense = category(user, "EXPENSE");
        write(user, UUID.randomUUID(), body(wallet, income, "INCOME", "0.10"), 201);
        write(user, UUID.randomUUID(), body(wallet, income, "INCOME", "0.20"), 201);
        var result = write(user, UUID.randomUUID(), body(wallet, expense, "EXPENSE", "0.05"), 201);
        assertThat(balance(user, wallet)).isEqualTo("0.25");
        assertThat(json(result).get("amount").asText()).isEqualTo("0.05");
        assertThat(json(result).get("amount").isTextual()).isTrue();
        assertThat(json(result).get("walletName").asText()).isEqualTo("Principal");
        assertThat(json(result).has("userId")).isFalse();
        assertThat(ledgerSum(user)).isEqualByComparingTo(balance(user, wallet));
    }

    @Test
    void normalizedReplayReturnsOriginalBodyAndDoesNotReapplyBalance() throws Exception {
        var user = user(); var wallet = wallet(user); var category = category(user, "INCOME"); var key = UUID.randomUUID();
        var first = body(wallet, category, "INCOME", "10");
        first.put("occurredAt", "2026-12-01T12:00:00.123456789Z"); first.put("description", " salary ");
        var initial = write(user, key, first, 201);
        var retry = body(wallet, category, "INCOME", "10.00");
        retry.put("occurredAt", "2026-12-01T09:00:00.123456-03:00"); retry.put("description", "salary");
        var replayed = write(user, key, retry, 201);
        assertThat(replayed.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("true");
        assertThat(json(replayed)).isEqualTo(json(initial));
        assertThat(balance(user, wallet)).isEqualTo("10.00");
        retry.put("amount", "11.00");
        assertThat(json(write(user, key, retry, 409)).get("code").asText()).isEqualTo("TX_IDEMPOTENCY_CONFLICT");
        assertThat(count("transactions", user)).isEqualTo(1);
        assertThat(count("transaction_requests", user)).isEqualTo(1);
    }

    @Test
    void insufficientFundsAndCategoryMismatchRollBackReservations() throws Exception {
        var user = user(); var wallet = wallet(user); var income = category(user, "INCOME"); var expense = category(user, "EXPENSE");
        var key = UUID.randomUUID();
        assertThat(json(write(user, key, body(wallet, expense, "EXPENSE", "10"), 409)).get("code").asText())
                .isEqualTo("WALLET_INSUFFICIENT_FUNDS");
        var mismatch = write(user, UUID.randomUUID(), body(wallet, expense, "INCOME", "10"), 400);
        assertThat(json(mismatch).get("details").get(0).get("field").asText()).isEqualTo("categoryId");
        assertThat(balance(user, wallet)).isEqualTo("0.00");
        assertThat(count("transaction_requests", user)).isZero();
        write(user, UUID.randomUUID(), body(wallet, income, "INCOME", "10"), 201);
        write(user, key, body(wallet, expense, "EXPENSE", "10"), 201);
        assertThat(balance(user, wallet)).isEqualTo("0.00");
        assertThat(count("transaction_requests", user)).isEqualTo(2);
    }

    @Test
    void rollbackAfterBalanceUpdateRemovesEveryPartialEffect() throws Exception {
        var user = user(); var wallet = wallet(user); var category = category(user, "INCOME");
        doThrow(new IllegalStateException("test-only injected storage failure")).when(store).insertEntry(any());
        write(user, UUID.randomUUID(), body(wallet, category, "INCOME", "10"), 500);
        assertThat(balance(user, wallet)).isEqualTo("0.00");
        assertThat(count("transactions", user)).isZero();
        assertThat(count("transaction_requests", user)).isZero();
    }

    @Test
    void concurrentExpensesCannotOverspendTheWallet() throws Exception {
        var user = user(); var wallet = wallet(user); var income = category(user, "INCOME"); var expense = category(user, "EXPENSE");
        write(user, UUID.randomUUID(), body(wallet, income, "INCOME", "100"), 201);
        var statuses = concurrent(
                () -> rawWrite(user, UUID.randomUUID(), body(wallet, expense, "EXPENSE", "80")),
                () -> rawWrite(user, UUID.randomUUID(), body(wallet, expense, "EXPENSE", "80")));
        assertThat(statuses.stream().map(value -> value.getResponse().getStatus()).toList()).containsExactlyInAnyOrder(201, 409);
        assertThat(balance(user, wallet)).isEqualTo("20.00");
        assertThat(count("transactions", user)).isEqualTo(2);
        assertThat(count("transaction_requests", user)).isEqualTo(2);
        assertThat(ledgerSum(user)).isEqualByComparingTo("20.00");
    }

    @Test
    void simultaneousSameKeyCreatesExactlyOneEntry() throws Exception {
        var user = user(); var wallet = wallet(user); var category = category(user, "INCOME"); var key = UUID.randomUUID();
        var results = concurrent(() -> rawWrite(user, key, body(wallet, category, "INCOME", "10")),
                () -> rawWrite(user, key, body(wallet, category, "INCOME", "10")));
        assertThat(results.stream().map(value -> value.getResponse().getStatus()).toList()).containsOnly(201);
        assertThat(json(results.get(0)).get("id")).isEqualTo(json(results.get(1)).get("id"));
        assertThat(results.stream().map(value -> value.getResponse().getHeader("Idempotency-Replayed")).toList())
                .containsExactlyInAnyOrder("true", "false");
        assertThat(balance(user, wallet)).isEqualTo("10.00");
        assertThat(count("transactions", user)).isEqualTo(1);
    }

    @Test
    void sameUserKeyAcrossWalletsConflictsButDifferentUsersCanReuseIt() throws Exception {
        var first = user(); var second = user(); var firstWallet = wallet(first); var anotherWallet = wallet(first);
        var secondWallet = wallet(second); var firstCategory = category(first, "INCOME"); var secondCategory = category(second, "INCOME");
        var key = UUID.randomUUID();
        write(first, key, body(firstWallet, firstCategory, "INCOME", "10"), 201);
        write(first, key, body(anotherWallet, firstCategory, "INCOME", "10"), 409);
        write(second, key, body(secondWallet, secondCategory, "INCOME", "20"), 201);
        assertThat(balance(first, anotherWallet)).isEqualTo("0.00");
        assertThat(balance(second, secondWallet)).isEqualTo("20.00");
    }

    @Test
    void forbidsForeignReadsWritesAndFilterIdsWithoutRevealingExistence() throws Exception {
        var owner = user(); var stranger = user(); var owned = wallet(owner); var foreign = wallet(stranger);
        var ownedCategory = category(owner, "INCOME"); var foreignCategory = category(stranger, "INCOME");
        var foreignEntry = json(write(stranger, UUID.randomUUID(), body(foreign, foreignCategory, "INCOME", "10"), 201)).get("id").asText();
        perform(owner, get("/api/wallets/" + foreign)).andExpect(status().isNotFound());
        perform(owner, get("/api/transactions/" + foreignEntry)).andExpect(status().isNotFound());
        perform(owner, get("/api/transactions").param("walletId", foreign.toString())).andExpect(status().isNotFound());
        perform(owner, get("/api/transactions").param("categoryId", foreignCategory.toString())).andExpect(status().isNotFound());
        write(owner, UUID.randomUUID(), body(foreign, ownedCategory, "INCOME", "1"), 404);
        write(owner, UUID.randomUUID(), body(owned, foreignCategory, "INCOME", "1"), 404);
        var statement = json(perform(owner, get("/api/transactions").param("userId", stranger.toString()))
                .andExpect(status().isOk()).andReturn());
        assertThat(statement.get("items").isEmpty()).isTrue();
        assertThat(balance(owner, owned)).isEqualTo("0.00");
        assertThat(count("transaction_requests", owner)).isZero();
    }

    @Test
    void exactNumericLimitIsAcceptedButOverflowCannotChangeBalance() throws Exception {
        var user = user(); var wallet = wallet(user); var category = category(user, "INCOME");
        write(user, UUID.randomUUID(), body(wallet, category, "INCOME", "99999999999999999.99"), 201);
        var result = write(user, UUID.randomUUID(), body(wallet, category, "INCOME", "0.01"), 409);
        assertThat(json(result).get("code").asText()).isEqualTo("WALLET_BALANCE_LIMIT_EXCEEDED");
        assertThat(balance(user, wallet)).isEqualTo("99999999999999999.99");
        assertThat(count("transaction_requests", user)).isEqualTo(1);
    }

    @Test
    void strictInputsCannotCreateLedgerEntries() throws Exception {
        var user = user(); var wallet = wallet(user); var category = category(user, "INCOME");
        for (String value : List.of("0", "-1", "1.001", "1e3", "100000000000000000.00")) {
            write(user, UUID.randomUUID(), body(wallet, category, "INCOME", value), 400);
        }
        var numeric = mapper.valueToTree(body(wallet, category, "INCOME", "10"));
        ((com.fasterxml.jackson.databind.node.ObjectNode) numeric).put("amount", 10);
        perform(user, post("/api/transactions").header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(numeric))).andExpect(status().isBadRequest());
        var unknown = body(wallet, category, "INCOME", "10"); unknown.put("userId", UUID.randomUUID().toString());
        write(user, UUID.randomUUID(), unknown, 400);
        perform(user, post("/api/transactions").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body(wallet, category, "INCOME", "10")))).andExpect(status().isBadRequest());
        assertThat(balance(user, wallet)).isEqualTo("0.00");
        assertThat(count("transaction_requests", user)).isZero();
    }

    @Test
    void paginatesAndAppliesHalfOpenPeriodAndTypeFilters() throws Exception {
        var user = user(); var wallet = wallet(user); var income = category(user, "INCOME"); var expense = category(user, "EXPENSE");
        write(user, UUID.randomUUID(), body(wallet, income, "INCOME", "100"), 201);
        var later = body(wallet, expense, "EXPENSE", "10"); later.put("occurredAt", "2026-12-02T12:00:00Z");
        write(user, UUID.randomUUID(), later, 201);
        var page = json(perform(user, get("/api/transactions").param("size", "1")).andExpect(status().isOk()).andReturn());
        assertThat(page.get("pagination").get("totalItems").asInt()).isEqualTo(2);
        assertThat(page.get("items").get(0).get("type").asText()).isEqualTo("EXPENSE");
        var filtered = json(perform(user, get("/api/transactions").param("walletId", wallet.toString())
                .param("from", OCCURRED).param("to", "2026-12-02T12:00:00Z").param("type", "INCOME"))
                .andExpect(status().isOk()).andReturn());
        assertThat(filtered.get("items").size()).isEqualTo(1);
        perform(user, get("/api/transactions").param("from", OCCURRED).param("to", OCCURRED)).andExpect(status().isBadRequest());
        perform(user, get("/api/wallets").param("size", "101")).andExpect(status().isBadRequest());
        perform(user, get("/api/categories").param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void databaseConstraintsRejectCrossOwnerLinksAndUnfinishedReservations() throws Exception {
        var first = user(); var second = user(); var wallet = wallet(first); var foreignCategory = category(second, "INCOME");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO lumora.transactions (id,user_id,wallet_id,category_id,type,amount,occurred_at,created_at)
                VALUES (?,?,?,?,'INCOME',1,now(),now())
                """, UUID.randomUUID(), first, wallet, foreignCategory)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO lumora.transaction_requests VALUES (?,?,?)",
                first, UUID.randomUUID(), UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE lumora.wallets SET balance=-1 WHERE id=?", wallet))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(balance(first, wallet)).isEqualTo("0.00");
    }

    @Test
    void missingTokenIsRejectedAndFinancialWritesCannotBeEditedOrDeleted() throws Exception {
        mvc.perform(get("/api/wallets")).andExpect(status().isUnauthorized());
        var user = user();
        perform(user, delete("/api/transactions/" + UUID.randomUUID())).andExpect(status().isForbidden());
        perform(user, patch("/api/transactions/" + UUID.randomUUID())).andExpect(status().isForbidden());
    }

    @Test
    void concurrentDifferentPayloadsForTheSameKeyCannotBothCommit() throws Exception {
        var user = user(); var wallet = wallet(user); var category = category(user, "INCOME"); var key = UUID.randomUUID();
        var results = concurrent(() -> rawWrite(user, key, body(wallet, category, "INCOME", "10")),
                () -> rawWrite(user, key, body(wallet, category, "INCOME", "20")));
        assertThat(results.stream().map(value -> value.getResponse().getStatus()).toList()).containsExactlyInAnyOrder(201, 409);
        var committed = results.stream().filter(value -> value.getResponse().getStatus() == 201).findFirst().orElseThrow();
        assertThat(balance(user, wallet)).isEqualTo(json(committed).get("amount").asText());
        assertThat(count("transactions", user)).isEqualTo(1);
        assertThat(count("transaction_requests", user)).isEqualTo(1);
    }

    @Test
    void walletAndCategoryListsAreActuallyPagedAndOwnerScoped() throws Exception {
        var user = user(); var other = user();
        wallet(user); wallet(user); wallet(user); wallet(other);
        var first = json(perform(user, get("/api/wallets").param("size", "2")).andExpect(status().isOk()).andReturn());
        var second = json(perform(user, get("/api/wallets").param("size", "2").param("page", "1"))
                .andExpect(status().isOk()).andReturn());
        assertThat(first.get("items").size()).isEqualTo(2);
        assertThat(second.get("items").size()).isEqualTo(1);
        assertThat(first.get("pagination").get("totalItems").asInt()).isEqualTo(3);
        for (int index = 0; index < 21; index++) {
            jdbc.update("INSERT INTO lumora.categories (id,user_id,name,type,created_at) VALUES (?,?,?, ?,now())",
                    UUID.randomUUID(), user, "Category fixture", index % 2 == 0 ? "INCOME" : "EXPENSE");
        }
        var categories = json(perform(user, get("/api/categories")).andExpect(status().isOk()).andReturn());
        assertThat(categories.get("items").size()).isEqualTo(20);
        var next = json(perform(user, get("/api/categories").param("page", "1")).andExpect(status().isOk()).andReturn());
        assertThat(next.get("items").size()).isEqualTo(1);
        var incomes = json(perform(user, get("/api/categories").param("type", "INCOME")).andExpect(status().isOk()).andReturn());
        assertThat(incomes.get("pagination").get("totalItems").asInt()).isEqualTo(11);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO lumora.users (id,email,password_hash,role,created_at) VALUES (?,?,?,'USER',now())",
                id, id + "@example.com", "test-only-profile-fixture");
        return id;
    }
    private UUID wallet(UUID user) throws Exception {
        return UUID.fromString(json(perform(user, post("/api/wallets").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Principal\"}")).andExpect(status().isCreated()).andReturn()).get("id").asText());
    }
    private UUID category(UUID user, String type) throws Exception {
        return UUID.fromString(json(perform(user, post("/api/categories").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Categoria de teste\",\"type\":\"" + type + "\"}"))
                .andExpect(status().isCreated()).andReturn()).get("id").asText());
    }
    private Map<String, String> body(UUID wallet, UUID category, String type, String amount) {
        return new HashMap<>(Map.of("walletId", wallet.toString(), "categoryId", category.toString(), "type", type,
                "amount", amount, "occurredAt", OCCURRED, "description", ""));
    }
    private org.springframework.test.web.servlet.ResultActions perform(UUID user, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(jwt().jwt(value -> value.subject(user.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"))));
    }
    private MvcResult rawWrite(UUID user, UUID key, Map<String, String> body) throws Exception {
        return perform(user, post("/api/transactions").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body))).andReturn();
    }
    private MvcResult write(UUID user, UUID key, Map<String, String> body, int expected) throws Exception {
        var result = rawWrite(user, key, body);
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(expected);
        return result;
    }
    private String balance(UUID user, UUID wallet) throws Exception {
        return json(perform(user, get("/api/wallets/" + wallet)).andExpect(status().isOk()).andReturn()).get("balance").asText();
    }
    private JsonNode json(MvcResult result) throws Exception { return mapper.readTree(result.getResponse().getContentAsString()); }
    private long count(String table, UUID user) { // Table names are fixed test literals, not user input.
        return jdbc.queryForObject("SELECT count(*) FROM lumora." + table + " WHERE user_id=?", Long.class, user);
    }
    private BigDecimal ledgerSum(UUID user) {
        return jdbc.queryForObject("SELECT coalesce(sum(CASE WHEN type='INCOME' THEN amount ELSE -amount END),0) FROM lumora.transactions WHERE user_id=?",
                BigDecimal.class, user);
    }
    private List<MvcResult> concurrent(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
        var ready = new CountDownLatch(2); var go = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var tasks = List.of(first, second).stream().map(action -> (Callable<MvcResult>) () -> {
                ready.countDown();
                if (!go.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test barrier timed out");
                return action.call();
            }).toList();
            var a = executor.submit(tasks.get(0)); var b = executor.submit(tasks.get(1));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue(); go.countDown();
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
        }
    }
}
