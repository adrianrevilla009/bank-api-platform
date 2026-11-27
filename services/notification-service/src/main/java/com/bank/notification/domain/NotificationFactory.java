package com.bank.notification.domain;

import com.bank.events.payments.v1.PaymentExecuted;
import com.bank.events.payments.v1.PaymentRejected;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Traduce un evento de dominio a la orden de notificación correspondiente. */
@Component
public class NotificationFactory {

    public Optional<NotificationCommand> from(Object event) {
        if (event instanceof PaymentExecuted e) {
            return Optional.of(new NotificationCommand(e.getEventId(), e.getPaymentId(), e.getDebtorAccountId(),
                    "PAYMENT_EXECUTED", "Tu pago de " + e.getAmount().toPlainString() + " " + e.getCurrency()
                    + " a " + e.getCreditorIban() + " se ha ejecutado."));
        }
        if (event instanceof PaymentRejected e) {
            return Optional.of(new NotificationCommand(e.getEventId(), e.getPaymentId(), e.getDebtorAccountId(),
                    "PAYMENT_REJECTED", "Tu pago no se ha realizado (" + e.getCode() + ")."));
        }
        return Optional.empty();
    }
}
