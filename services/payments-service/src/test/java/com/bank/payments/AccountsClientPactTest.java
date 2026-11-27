package com.bank.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.bank.payments.client.AccountNotAccessibleException;
import com.bank.payments.client.AccountsClient;
import com.bank.payments.client.InsufficientFundsException;
import com.bank.payments.client.ServiceTokenInterceptor;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Pacto dirigido por el consumidor: payments-service declara QUÉ usa de accounts-service (solo el campo id de la
 * retención y los códigos de error). El proveedor verifica este pacto en su propio build. Si el proveedor quiere
 * cambiar algo que nadie usa, puede; si cambia algo que sí se usa, su build falla antes de desplegar.
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "accounts-service", pactVersion = PactSpecVersion.V3)
class AccountsClientPactTest {

    static final String RICH = "aaaaaaaa-0000-0000-0000-000000000001";
    static final String POOR = "aaaaaaaa-0000-0000-0000-000000000002";
    static final String KEY = "6f9619ff-8b86-d011-b42d-00c04fc964ff";
    static final String HOLD_BODY = "{\"amount\":{\"amount\":\"25.00\",\"currency\":\"EUR\"},\"reference\":\"payment:test\"}";

    private static AccountsClient client(MockServer server) {
        ServiceTokenInterceptor token = mock(ServiceTokenInterceptor.class);
        when(token.token()).thenReturn("service-token");
        return new AccountsClient(server.getUrl(), token);
    }

    @Pact(consumer = "payments-service", provider = "accounts-service")
    RequestResponsePact createHold(PactDslWithProvider builder) {
        return builder
                .given("account " + RICH + " belongs to the caller and has enough funds")
                .uponReceiving("a hold request within the available balance")
                .method("POST").path("/v1/accounts/" + RICH + "/holds")
                .matchHeader("Authorization", "Bearer .+", "Bearer service-token")
                .matchHeader("Idempotency-Key", "[0-9a-fA-F-]{36}", KEY)
                .headers("Content-Type", "application/json")
                .body(HOLD_BODY)
                .willRespondWith().status(201)
                .headers(Map.of("Content-Type", "application/json"))
                .body(new PactDslJsonBody().uuid("id", "11111111-2222-3333-4444-555555555555"))
                .toPact();
    }

    @Pact(consumer = "payments-service", provider = "accounts-service")
    RequestResponsePact insufficientFunds(PactDslWithProvider builder) {
        return builder
                .given("account " + POOR + " has insufficient funds")
                .uponReceiving("a hold request above the available balance")
                .method("POST").path("/v1/accounts/" + POOR + "/holds")
                .matchHeader("Authorization", "Bearer .+", "Bearer service-token")
                .matchHeader("Idempotency-Key", "[0-9a-fA-F-]{36}", KEY)
                .headers("Content-Type", "application/json")
                .body("{\"amount\":{\"amount\":\"99999.00\",\"currency\":\"EUR\"},\"reference\":\"payment:test\"}")
                .willRespondWith().status(422)
                .headers(Map.of("Content-Type", "application/problem+json"))
                .body(new PactDslJsonBody().stringValue("code", "INSUFFICIENT_FUNDS"))
                .toPact();
    }

    @Pact(consumer = "payments-service", provider = "accounts-service")
    RequestResponsePact ownAccount(PactDslWithProvider builder) {
        return builder
                .given("account " + RICH + " belongs to the caller and has enough funds")
                .uponReceiving("a read of the caller's own account")
                .method("GET").path("/v1/accounts/" + RICH)
                .matchHeader("Authorization", "Bearer .+", "Bearer user-token")
                .willRespondWith().status(200)
                .toPact();
    }

    @Pact(consumer = "payments-service", provider = "accounts-service")
    RequestResponsePact foreignAccount(PactDslWithProvider builder) {
        return builder
                .given("account " + POOR + " belongs to another user")
                .uponReceiving("a read of an account owned by someone else")
                .method("GET").path("/v1/accounts/" + POOR)
                .matchHeader("Authorization", "Bearer .+", "Bearer user-token")
                .willRespondWith().status(404)
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "createHold")
    void holdIsCreated(MockServer server) {
        UUID id = client(server).createHold(UUID.fromString(RICH), UUID.fromString(KEY), new BigDecimal("25.00"),
                "EUR", "payment:test");
        assertThat(id).isNotNull();
    }

    @Test
    @PactTestFor(pactMethod = "insufficientFunds")
    void insufficientFundsIsABusinessError(MockServer server) {
        assertThatThrownBy(() -> client(server).createHold(UUID.fromString(POOR), UUID.fromString(KEY),
                new BigDecimal("99999.00"), "EUR", "payment:test")).isInstanceOf(InsufficientFundsException.class);
    }

    @Test
    @PactTestFor(pactMethod = "ownAccount")
    void ownAccountIsAccepted(MockServer server) {
        client(server).assertOwnedByCaller(UUID.fromString(RICH), "user-token");
    }

    @Test
    @PactTestFor(pactMethod = "foreignAccount")
    void foreignAccountLooksNonExistent(MockServer server) {
        assertThatThrownBy(() -> client(server).assertOwnedByCaller(UUID.fromString(POOR), "user-token"))
                .isInstanceOf(AccountNotAccessibleException.class);
    }
}
