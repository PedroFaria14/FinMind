package com.lumora;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "lumora.assistant.mode=MOCK")
@AutoConfigureMockMvc
class DatabaseOutageIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(TestImages.POSTGRES);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("lumora.security.jwt.secret-base64", () -> TestKeys.JWT_SECRET);
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean DataSource datasource;

    @Test
    void terminatingTheLeasedConnectionBeforeJpaQueryReturns503AndPoolRecovers() throws Exception {
        var owner = UUID.randomUUID();
        jdbc.update("INSERT INTO lumora.users VALUES (?,?,?,'USER',now())", owner, owner + "@example.com", "fixture-only");
        var terminate = new AtomicBoolean(true);
        doAnswer(invocation -> {
            Connection connection = (Connection) invocation.callRealMethod();
            return Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                if (method.getName().equals("prepareStatement") && terminate.compareAndSet(true, false)) {
                    int pid;
                    try (var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT pg_backend_pid()")) {
                        rows.next(); pid = rows.getInt(1);
                    }
                    try (var admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                         var statement = admin.prepareStatement("SELECT pg_terminate_backend(?)")) {
                        statement.setInt(1, pid);
                        try (var rows = statement.executeQuery()) { rows.next(); assertThat(rows.getBoolean(1)).isTrue(); }
                    }
                }
                try { return method.invoke(connection, args); }
                catch (InvocationTargetException exception) { throw exception.getCause(); }
            });
        }).when(datasource).getConnection();

        var result = mvc.perform(get("/api/assistant/history").with(jwt().jwt(value -> value.subject(owner.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_USER")))).andReturn();
        assertThat(terminate).isFalse();
        assertThat(result.getResponse().getStatus()).as("exception chain: %s", chain(result.getResolvedException())).isEqualTo(503);
        assertThat(result.getResponse().getContentAsString()).contains("ASSISTANT_DATABASE_UNAVAILABLE").doesNotContain("select ue", "password_hash");
        mvc.perform(get("/api/users/me").with(jwt().jwt(value -> value.subject(owner.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(owner.toString()));
    }

    private String chain(Throwable exception) {
        var description = new StringBuilder();
        for (int depth = 0; exception != null && depth < 32; depth++, exception = exception.getCause()) {
            description.append(exception.getClass().getName());
            if (exception instanceof SQLException sql) description.append('[').append(sql.getSQLState()).append(']');
            description.append(" -> ");
        }
        return description.toString();
    }
}
