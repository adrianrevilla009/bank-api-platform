package com.bank.notification.messaging;

import com.bank.notification.domain.NotificationCommand;

/** Puerto de salida: en un banco real sería el proveedor de email/push; aquí se sustituye por un registro. */
public interface EmailSender {
    void send(NotificationCommand command);
}
