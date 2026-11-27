package com.bank.notification.messaging;

import com.bank.notification.config.RabbitConfig;
import com.bank.notification.domain.NotificationCommand;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Trabajador de la cola. RabbitMQ entrega "al menos una vez", así que puede repetir un mensaje:
 * la clave de idempotencia en Redis (SET NX con caducidad) evita enviar el mismo aviso dos veces.
 * Si el envío falla, la clave se borra para que el reintento pueda volver a intentarlo.
 */
@Component
public class EmailWorker {

    static final Duration TTL = Duration.ofHours(24);

    private final EmailSender sender;
    private final StringRedisTemplate redis;
    private final Counter sent;
    private final Counter duplicates;

    public EmailWorker(EmailSender sender, StringRedisTemplate redis, MeterRegistry metrics) {
        this.sender = sender;
        this.redis = redis;
        this.sent = metrics.counter("notifications.sent");
        this.duplicates = metrics.counter("notifications.duplicates");
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void handle(NotificationCommand command) {
        String key = "notification:" + command.eventId();
        Boolean first = redis.opsForValue().setIfAbsent(key, "1", TTL);
        if (!Boolean.TRUE.equals(first)) {
            duplicates.increment();
            return;
        }
        try {
            sender.send(command);
            sent.increment();
        } catch (RuntimeException e) {
            redis.delete(key); // permite que el reintento vuelva a intentar el envío
            throw e;          // Spring AMQP reintenta y, agotados los intentos, manda el mensaje a la DLQ
        }
    }
}
