package com.bank.accounts.messaging;

import com.bank.accounts.service.AccountService;
import com.bank.events.payments.v1.PaymentExecuted;
import com.bank.events.payments.v1.PaymentRejected;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consume los eventos de pago del topic bank.payment.events (esquemas Avro en el Schema Registry).
 * PaymentExecuted convierte la retención en cargo; PaymentRejected no requiere acción aquí
 * (payments-service ya liberó la retención al compensar la saga).
 */
@Component
public class PaymentEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventsListener.class);

    private final AccountService service;

    public PaymentEventsListener(AccountService service) {
        this.service = service;
    }

    @KafkaListener(topics = "bank.payment.events", groupId = "accounts-service")
    public void onEvent(Object event) {
        if (event instanceof PaymentExecuted executed) {
            MDC.put("correlationId", executed.getCorrelationId());
            try {
                service.captureHold(executed.getEventId(), UUID.fromString(executed.getDebtorAccountId()),
                        UUID.fromString(executed.getHoldId()), "Pago " + executed.getReference());
                log.info("Retención {} convertida en cargo", executed.getHoldId());
            } finally {
                MDC.remove("correlationId");
            }
        } else if (event instanceof PaymentRejected rejected) {
            log.debug("Pago {} rechazado ({}): sin acción en cuentas", rejected.getPaymentId(), rejected.getCode());
        } else {
            log.warn("Evento desconocido ignorado: {}", event == null ? null : event.getClass().getName());
        }
    }
}
