package com.bank.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.bank.events.payments.v1.PaymentRejected;
import com.bank.payments.outbox.OutboxPublisher;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

/** Comprueba el formato del evento escrito en la outbox, con un Schema Registry simulado (mock://). */
class OutboxPublisherTest {

    @Test
    void writesConfluentWireFormatAndDeletesRowInSameTransaction() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        OutboxPublisher publisher = new OutboxPublisher(jdbc, "mock://outbox-test", "bank.payment.events");

        publisher.publish(PaymentRejected.newBuilder()
                .setEventId(UUID.randomUUID().toString()).setOccurredAt(Instant.now())
                .setPaymentId(UUID.randomUUID().toString()).setDebtorAccountId(UUID.randomUUID().toString())
                .setCode("FRAUD_SUSPECTED").setReason("test").build(), "agg-1");

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(startsWith("INSERT INTO outbox"), any(), any(), any(), any(), payload.capture());
        byte[] bytes = (byte[]) payload.getValue();
        assertThat(bytes[0]).as("byte mágico de Confluent").isEqualTo((byte) 0);
        verify(jdbc).update(startsWith("DELETE FROM outbox"), any(Object.class));
    }
}
