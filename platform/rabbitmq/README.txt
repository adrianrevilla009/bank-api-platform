La topología (exchange, cola, DLX y DLQ) la declara notification-service al arrancar (RabbitConfig.java).
Para inspeccionar la cola de mensajes muertos: http://localhost:15672 (bank / bank) -> Queues -> notifications.email.dlq
