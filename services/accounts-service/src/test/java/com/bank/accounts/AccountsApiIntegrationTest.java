package com.bank.accounts;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Prueba de integración con PostgreSQL real (Testcontainers): migraciones Flyway, JPA, seguridad y contrato. */
@Testcontainers
@SpringBootTest(properties = {"spring.kafka.listener.auto-startup=false",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri="})
@AutoConfigureMockMvc
class AccountsApiIntegrationTest {

    static final String ALICE = "11111111-1111-1111-1111-111111111111";
    static final String ALICE_ACCOUNT = "aaaaaaaa-0000-0000-0000-000000000001";
    static final String BOB_ACCOUNT = "aaaaaaaa-0000-0000-0000-000000000002";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://localhost:0/jwks");
    }

    @Autowired
    MockMvc mvc;

    @Test
    void ownerCanReadOwnAccount() throws Exception {
        mvc.perform(get("/v1/accounts/" + ALICE_ACCOUNT)
                        .with(jwt().jwt(j -> j.subject(ALICE)).authorities(() -> "SCOPE_accounts:read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance.amount").value("5000.00"));
    }

    @Test
    void otherUsersAccountIsNotFound() throws Exception {
        mvc.perform(get("/v1/accounts/" + BOB_ACCOUNT)
                        .with(jwt().jwt(j -> j.subject(ALICE)).authorities(() -> "SCOPE_accounts:read")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void missingScopeIsForbidden() throws Exception {
        mvc.perform(get("/v1/accounts/" + ALICE_ACCOUNT)
                        .with(jwt().jwt(j -> j.subject(ALICE)).authorities(() -> "SCOPE_payments:read")))
                .andExpect(status().isForbidden());
    }

    @Test
    void holdIsIdempotent() throws Exception {
        String key = UUID.randomUUID().toString();
        String body = "{\"amount\":{\"amount\":\"10.00\",\"currency\":\"EUR\"},\"reference\":\"it\"}";
        String first = mvc.perform(post("/v1/accounts/" + ALICE_ACCOUNT + "/holds")
                        .with(jwt().authorities(() -> "SCOPE_accounts:holds"))
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String second = mvc.perform(post("/v1/accounts/" + ALICE_ACCOUNT + "/holds")
                        .with(jwt().authorities(() -> "SCOPE_accounts:holds"))
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(second).isEqualTo(first);
    }

    @Test
    void holdAboveBalanceIsUnprocessable() throws Exception {
        mvc.perform(post("/v1/accounts/" + BOB_ACCOUNT + "/holds")
                        .with(jwt().authorities(() -> "SCOPE_accounts:holds"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":{\"amount\":\"99999.00\",\"currency\":\"EUR\"}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
    }
}
