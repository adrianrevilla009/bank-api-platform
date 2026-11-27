package com.bank.notification.domain;

/**
 * Orden de enviar un aviso. A diferencia de un evento (algo que ocurrió), es una instrucción dirigida a un
 * trabajador concreto: por eso viaja por RabbitMQ (cola de trabajo) y no por Kafka (registro de hechos).
 */
public record NotificationCommand(String eventId, String paymentId, String accountId, String kind, String text) {
}
