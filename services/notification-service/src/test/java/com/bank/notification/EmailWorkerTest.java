package com.bank.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.bank.notification.domain.NotificationCommand;
import com.bank.notification.messaging.EmailSender;
import com.bank.notification.messaging.EmailWorker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class EmailWorkerTest {

    EmailSender sender = mock(EmailSender.class);
    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    ValueOperations<String, String> ops = mock(ValueOperations.class);
    EmailWorker worker;
    NotificationCommand command = new NotificationCommand("evt-1", "p-1", "a-1", "PAYMENT_EXECUTED", "texto");

    EmailWorkerTest() {
        when(redis.opsForValue()).thenReturn(ops);
        worker = new EmailWorker(sender, redis, new SimpleMeterRegistry());
    }

    @Test
    void firstDeliverySendsTheNotification() {
        when(ops.setIfAbsent(eq("notification:evt-1"), anyString(), any(Duration.class))).thenReturn(true);
        worker.handle(command);
        verify(sender).send(command);
    }

    @Test
    void repeatedDeliveryIsIgnored() {
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
        worker.handle(command);
        verifyNoInteractions(sender);
    }

    @Test
    void failedSendReleasesTheKeySoTheRetryCanTryAgain() {
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        doThrow(new IllegalStateException("proveedor caído")).when(sender).send(command);
        try {
            worker.handle(command);
        } catch (IllegalStateException expected) {
            // se relanza para que Spring AMQP reintente
        }
        verify(redis).delete("notification:evt-1");
    }
}
