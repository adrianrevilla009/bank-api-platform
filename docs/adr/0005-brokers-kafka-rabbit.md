# ADR 0005 — Kafka para hechos, RabbitMQ para trabajo

- Estado: aceptada

## Contexto
Hay dos necesidades distintas: difundir hechos que varios sistemas consumen y pueden releer (eventos de pago), y repartir tareas a un trabajador con reintentos y cola de errores (enviar una notificación).

## Decisión
- **Kafka** para eventos de dominio: registro ordenado por clave, retención, varios grupos de consumidores, reproducción histórica.
- **RabbitMQ** para órdenes de trabajo: reintentos por mensaje, cola de mensajes muertos, enrutado flexible.
- `notification-service` hace de puente: consume el evento de Kafka y encola la orden en RabbitMQ.

## Consecuencias
- Dos brokers que operar. Compensa porque cada uno se usa para lo que hace mejor.
- Un evento de Kafka nunca contiene órdenes ("envía un email"); un mensaje de RabbitMQ nunca es la fuente de verdad de un hecho.
