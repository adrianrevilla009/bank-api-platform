package com.bank.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.bank.events.payments.v1.PaymentExecuted;
import com.bank.events.payments.v1.PaymentRejected;
import com.bank.notification.domain.NotificationFactory;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class NotificationFactoryTest {

    private final NotificationFactory factory = new NotificationFactory();

    @Test
    void executedPaymentProducesNotification() {
        PaymentExecuted event = PaymentExecuted.newBuilder().setEventId("e1").setOccurredAt(Instant.now())
                .setPaymentId("p1").setDebtorAccountId("a1").setCreditorIban("DE89370400440532013000")
                .setAmount(new BigDecimal("12.50")).setCurrency("EUR").setHoldId("h1").build();
        assertThat(factory.from(event)).get().extracting("kind").isEqualTo("PAYMENT_EXECUTED");
    }

    @Test
    void rejectedPaymentProducesNotification() {
        PaymentRejected event = PaymentRejected.newBuilder().setEventId("e2").setOccurredAt(Instant.now())
                .setPaymentId("p1").setDebtorAccountId("a1").setCode("FRAUD_SUSPECTED").build();
        assertThat(factory.from(event)).get().extracting("kind").isEqualTo("PAYMENT_REJECTED");
    }

    @Test
    void unknownEventsAreIgnored() {
        assertThat(factory.from("otra cosa")).isEmpty();
    }
}
