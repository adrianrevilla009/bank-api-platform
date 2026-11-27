package com.bank.accounts;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Verificación del lado proveedor: reproduce contra el servicio real las peticiones que payments-service
 * (consumidor) declaró en su pacto. Si accounts-service cambia algo que payments usa, este test falla
 * antes de desplegar (y can-i-deploy lo impide en el pipeline).
 */
@Testcontainers
@Provider("accounts-service")
@PactFolder("../../contracts/pacts")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.kafka.listener.auto-startup=false",
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:0/jwks"})
class AccountsPactProviderTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @LocalServerPort
    int port;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp(PactVerificationContext context) {
        when(jwtDecoder.decode(anyString())).thenReturn(Jwt.withTokenValue("t").header("alg", "none")
                .claim("scope", "accounts:holds accounts:read").subject("11111111-1111-1111-1111-111111111111")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build());
        context.setTarget(new HttpTestTarget("localhost", port));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyPact(PactVerificationContext context) {
        context.verifyInteraction();
    }

    // Los datos de demostración de Flyway (V2) ya contienen los estados que pide el consumidor;
    // los métodos @State existen para que cada interacción declare el suyo de forma explícita.
    @State("account aaaaaaaa-0000-0000-0000-000000000001 belongs to the caller and has enough funds")
    void accountWithFunds() {
    }

    @State("account aaaaaaaa-0000-0000-0000-000000000002 has insufficient funds")
    void accountWithoutFunds() {
    }

    @State("account aaaaaaaa-0000-0000-0000-000000000002 belongs to another user")
    void accountOfAnotherUser() {
    }
}
