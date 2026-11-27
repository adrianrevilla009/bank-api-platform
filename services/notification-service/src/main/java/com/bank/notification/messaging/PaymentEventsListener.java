package com.bank.notification.messaging;

import com.bank.notification.config.RabbitConfig;
import com.bank.notification.domain.NotificationFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Kafka (hechos) → RabbitMQ (trabajo): cada evento relevante se convierte en una orden de notificación. */
@Component
public class PaymentEventsListener {

    private final NotificationFactory factory;
    private final RabbitTemplate rabbit;

    public PaymentEventsListener(NotificationFactory factory, RabbitTemplate rabbit) {
        this.factory = factory;
        this.rabbit = rabbit;
    }

    @KafkaListener(topics = "bank.payment.events", groupId = "notification-service")
    public void onEvent(Object event) {
        factory.from(event).ifPresent(command ->
                rabbit.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY, command));
    }
}
