package com.bank.notification.messaging;

import com.bank.notification.domain.NotificationCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(NotificationCommand command) {
        // Nunca se escriben datos personales completos en logs: solo identificadores y tipo.
        log.info("Notificación {} enviada para el pago {}", command.kind(), command.paymentId());
    }
}
