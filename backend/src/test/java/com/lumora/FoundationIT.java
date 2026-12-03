package com.lumora;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.json.JsonCompareMode;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "lumora.assistant.mode=MOCK")
@AutoConfigureMockMvc
class FoundationIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(TestImages.POSTGRES);

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("lumora.security.jwt.secret-base64", () -> TestKeys.JWT_SECRET);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Flyway flyway;

    @Test
    void usesPatchedPostgresAndAlignedTomcatRuntime() throws Exception {
        assertThat(jdbc.queryForObject("show server_version", String.class)).startsWith("17.12");
        assertThat(org.apache.catalina.util.ServerInfo.getServerNumber()).startsWith("11.0.27.");
        assertThat(org.springframework.core.SpringVersion.getVersion()).isEqualTo("7.0.11");
        var helper = POSTGRES.execInContainer("/usr/local/bin/gosu", "--version");
        assertThat(helper.getExitCode()).isZero(); assertThat(helper.getStdout()).contains("go1.27.3");
    }

    @Test
    void appliesAndValidatesMigrationAgainstPostgresql() {
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("5");
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.schemata where schema_name = 'lumora'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void exposesStatusAndGroupNamesWithoutComponentDetails() throws Exception {
        mvc.perform(get("/actuator/health").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"status\":\"UP\",\"groups\":[\"liveness\",\"readiness\"]}",
                        JsonCompareMode.STRICT));
    }

    @Test
    void exposesLivenessAndDatabaseReadiness() throws Exception {
        for (String group : new String[]{"liveness", "readiness"}) {
            mvc.perform(get("/actuator/health/" + group).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk())
                    .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
        }
    }

    @Test
    void doesNotExposeEnvironmentOrActuatorDiscovery() throws Exception {
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator")).andExpect(status().isUnauthorized());
    }

    @Test
    void returnsProblemDetailForUnsupportedRepresentation() throws Exception {
        mvc.perform(get("/actuator/health").accept(MediaType.TEXT_PLAIN))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(406));
    }
}
