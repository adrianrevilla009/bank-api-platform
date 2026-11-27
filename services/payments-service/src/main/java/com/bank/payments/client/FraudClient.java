package com.bank.payments.client;

import com.bank.fraud.v1.CheckPaymentRequest;
import com.bank.fraud.v1.CheckPaymentResponse;
import com.bank.fraud.v1.Decision;
import com.bank.fraud.v1.FraudServiceGrpc;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.springframework.stereotype.Component;

/**
 * Cliente gRPC del antifraude. Llamada interna entre servicios: contrato binario (protobuf), baja latencia
 * y plazo (deadline) explícito. Si el antifraude falla, se reintenta y, si sigue fallando, el circuito se abre
 * y el pago se rechaza con 503 en lugar de ejecutarse sin control (fallar cerrado).
 */
@Component
public class FraudClient {

    public record Verdict(boolean approved, String reason) {
    }

    @GrpcClient("fraud")
    private FraudServiceGrpc.FraudServiceBlockingStub stub;

    @CircuitBreaker(name = "fraud", fallbackMethod = "unavailable")
    @Retry(name = "fraud")
    public Verdict check(UUID paymentId, UUID debtorAccountId, String creditorIban, BigDecimal amount, String currency) {
        CheckPaymentResponse response = stub.withDeadlineAfter(500, TimeUnit.MILLISECONDS)
                .checkPayment(CheckPaymentRequest.newBuilder()
                        .setPaymentId(paymentId.toString())
                        .setDebtorAccountId(debtorAccountId.toString())
                        .setCreditorIban(creditorIban)
                        .setAmount(amount.toPlainString())
                        .setCurrency(currency)
                        .build());
        return new Verdict(response.getDecision() == Decision.DECISION_APPROVE, response.getReason());
    }

    @SuppressWarnings("unused")
    public Verdict unavailable(UUID paymentId, UUID debtorAccountId, String creditorIban, BigDecimal amount,
                                String currency, Throwable cause) {
        throw new DownstreamUnavailableException("antifraude", cause);
    }
}
