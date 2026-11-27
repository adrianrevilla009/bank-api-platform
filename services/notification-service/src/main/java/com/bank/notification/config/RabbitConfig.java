package com.bank.notification.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topología de RabbitMQ:
 *   notifications (direct) --email--> notifications.email --(rechazo tras reintentos)--> notifications.dlx --> notifications.email.dlq
 * Un mensaje que falla se reintenta con espera creciente (ver application.yml) y, agotados los intentos,
 * va a la cola de mensajes muertos para inspección y reproceso manual, sin bloquear al resto.
 */
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "notifications";
    public static final String DLX = "notifications.dlx";
    public static final String QUEUE = "notifications.email";
    public static final String DLQ = "notifications.email.dlq";
    public static final String ROUTING_KEY = "email";

    @Bean
    DirectExchange notificationsExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX, true, false);
    }

    @Bean
    Queue emailQueue() {
        return QueueBuilder.durable(QUEUE).withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", ROUTING_KEY).build();
    }

    @Bean
    Queue emailDeadLetterQueue() {
        return QueueBuilder.durable(DLQ).build();
    }

    @Bean
    Binding emailBinding() {
        return BindingBuilder.bind(emailQueue()).to(notificationsExchange()).with(ROUTING_KEY);
    }

    @Bean
    Binding deadLetterBinding() {
        return BindingBuilder.bind(emailDeadLetterQueue()).to(deadLetterExchange()).with(ROUTING_KEY);
    }

    @Bean
    MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
