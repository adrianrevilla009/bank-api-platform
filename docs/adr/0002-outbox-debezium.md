# ADR 0002 — Outbox transaccional con Debezium para publicar eventos

- Estado: aceptada

## Contexto
`payments-service` debe guardar el pago y publicar `PaymentExecuted`. Hacer ambas cosas por separado (escribir en base de datos y luego en Kafka) puede dejar el sistema inconsistente si falla entre las dos.

## Decisión
El servicio escribe el evento en la tabla `outbox` en la misma transacción que el pago. Debezium lee el WAL de PostgreSQL y lo publica en Kafka (EventRouter). El payload se guarda ya serializado en Avro con formato Confluent.

## Alternativas descartadas
- Transacción distribuida (2PC) entre base de datos y Kafka: compleja, frágil y lenta.
- Publicar tras el commit sin más: puede perder el evento.
- Sondeo de la tabla outbox por un proceso propio: más código y más latencia que leer el WAL.

## Consecuencias
- Entrega al menos una vez: los consumidores deben ser idempotentes (inbox con `eventId`).
- Dependencia operativa de Kafka Connect y de `wal_level=logical`.
- Se serializa al escribir, así que `payments-service` necesita alcanzar el Schema Registry en ese momento.
