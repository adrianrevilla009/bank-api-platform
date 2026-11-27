package com.bank.payments.service;

import com.bank.events.payments.v1.PaymentExecuted;
import com.bank.events.payments.v1.PaymentRejected;
import com.bank.payments.outbox.OutboxPublisher;
import com.bank.payments.persistence.IdempotencyKeyEntity;
import com.bank.payments.persistence.IdempotencyKeyRepository;
import com.bank.payments.persistence.PaymentEntity;
import com.bank.payments.persistence.PaymentRepository;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Único punto que escribe en base de datos. Cada método es UNA transacción corta que guarda el pago, la clave de
 * idempotencia y el evento (outbox) juntos. Las llamadas a otros servicios se hacen fuera, nunca con una
 * transacción abierta.
 */
@Component
public class PaymentRecorder {

    private final PaymentRepository payments;
    private final IdempotencyKeyRepository keys;
    private final OutboxPublisher outbox;

    public PaymentRecorder(PaymentRepository payments, IdempotencyKeyRepository keys, OutboxPublisher outbox) {
        this.payments = payments;
        this.keys = keys;
        this.outbox = outbox;
    }

    @Transactional
    public PaymentEntity recordExecuted(PaymentEntity payment, UUID holdId, UUID idempotencyKey, String requestHash) {
        payment.execute(holdId);
        payments.save(payment);
        keys.save(new IdempotencyKeyEntity(idempotencyKey, payment.getOwnerId(), requestHash, payment.getId()));
        outbox.publish(PaymentExecuted.newBuilder()
                .setEventId(UUID.randomUUID().toString())
                .setOccurredAt(Instant.now())
                .setCorrelationId(org.slf4j.MDC.get("correlationId"))
                .setPaymentId(payment.getId().toString())
                .setDebtorAccountId(payment.getDebtorAccountId().toString())
                .setCreditorIban(payment.getCreditorIban())
                .setAmount(payment.getAmount().setScale(2, RoundingMode.UNNECESSARY))
                .setCurrency(payment.getCurrency())
                .setHoldId(holdId.toString())
                .setReference(payment.getReference())
                .build(), payment.getId().toString());
        return payment;
    }

    @Transactional
    public PaymentEntity recordRejected(PaymentEntity payment, String code, String reason, UUID idempotencyKey,
                                        String requestHash) {
        payment.reject(code);
        payments.save(payment);
        keys.save(new IdempotencyKeyEntity(idempotencyKey, payment.getOwnerId(), requestHash, payment.getId()));
        outbox.publish(PaymentRejected.newBuilder()
                .setEventId(UUID.randomUUID().toString())
                .setOccurredAt(Instant.now())
                .setCorrelationId(org.slf4j.MDC.get("correlationId"))
                .setPaymentId(payment.getId().toString())
                .setDebtorAccountId(payment.getDebtorAccountId().toString())
                .setCode(code)
                .setReason(reason)
                .build(), payment.getId().toString());
        return payment;
    }
}
