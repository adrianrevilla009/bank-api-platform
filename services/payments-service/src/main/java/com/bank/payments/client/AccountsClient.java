package com.bank.payments.client;

import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Cliente REST de accounts-service, construido contra su contrato OpenAPI (accounts-api.v1).
 * - Comprobar la cuenta se hace con el token del USUARIO: accounts-service aplica su regla de propiedad.
 * - Crear/liberar retenciones se hace con un token de SERVICIO (client credentials, scope accounts:holds).
 * Resiliencia: circuit breaker + reintentos (seguros porque la retención es idempotente) + bulkhead.
 */
@Component
public class AccountsClient {

    private final RestClient rest;
    private final ServiceTokenInterceptor serviceToken;

    public AccountsClient(@Value("${bank.accounts.url}") String baseUrl, ServiceTokenInterceptor serviceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(300));
        factory.setReadTimeout(Duration.ofSeconds(2)); // plazo máximo: nunca esperar indefinidamente a otro servicio
        this.rest = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.serviceToken = serviceToken;
    }

    @CircuitBreaker(name = "accounts", fallbackMethod = "unavailableOwned")
    @Retry(name = "accounts")
    @Bulkhead(name = "accounts")
    public void assertOwnedByCaller(UUID accountId, String userToken) {
        rest.get().uri("/v1/accounts/{id}", accountId)
                .headers(h -> h.setBearerAuth(userToken))
                .retrieve()
                .onStatus(s -> s == HttpStatus.NOT_FOUND || s == HttpStatus.FORBIDDEN, (req, res) -> {
                    throw new AccountNotAccessibleException();
                })
                .toBodilessEntity();
    }

    /** @return identificador de la retención creada (o la ya existente, si la clave se repite). */
    @CircuitBreaker(name = "accounts", fallbackMethod = "unavailableHold")
    @Retry(name = "accounts")
    @Bulkhead(name = "accounts")
    public UUID createHold(UUID accountId, UUID holdIdempotencyKey, BigDecimal amount, String currency, String reference) {
        Map<?, ?> body = rest.post().uri("/v1/accounts/{id}/holds", accountId)
                .headers(h -> h.setBearerAuth(serviceToken.token()))
                .header("Idempotency-Key", holdIdempotencyKey.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", Map.of("amount", amount.toPlainString(), "currency", currency),
                        "reference", reference))
                .retrieve()
                .onStatus(s -> s == HttpStatus.UNPROCESSABLE_ENTITY, (req, res) -> {
                    throw new InsufficientFundsException();
                })
                .body(Map.class);
        return UUID.fromString((String) body.get("id"));
    }

    /** Compensación de la saga: devolver los fondos retenidos. DELETE es idempotente. */
    @CircuitBreaker(name = "accounts")
    @Retry(name = "accounts")
    public void releaseHold(UUID accountId, UUID holdId) {
        rest.delete().uri("/v1/accounts/{id}/holds/{holdId}", accountId, holdId)
                .headers(h -> h.setBearerAuth(serviceToken.token()))
                .retrieve().toBodilessEntity();
    }

    @SuppressWarnings("unused")
    public void unavailableOwned(UUID accountId, String userToken, Throwable cause) {
        rethrowBusiness(cause);
        throw new DownstreamUnavailableException("accounts-service", cause);
    }

    @SuppressWarnings("unused")
    public UUID unavailableHold(UUID accountId, UUID key, BigDecimal amount, String currency, String reference,
                                 Throwable cause) {
        rethrowBusiness(cause);
        throw new DownstreamUnavailableException("accounts-service", cause);
    }

    /** Los errores de negocio no son fallos del servicio: se propagan tal cual, sin convertirlos en 503. */
    private static void rethrowBusiness(Throwable cause) {
        if (cause instanceof AccountNotAccessibleException e) {
            throw e;
        }
        if (cause instanceof InsufficientFundsException e) {
            throw e;
        }
    }
}
