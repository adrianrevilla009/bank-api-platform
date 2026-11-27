package com.bank.payments.outbox;

import io.confluent.kafka.serializers.KafkaAvroSerializer;
import java.util.Map;
import java.util.UUID;
import org.apache.avro.specific.SpecificRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Patrón outbox transaccional. El servicio NO publica en Kafka: escribe el evento en la tabla outbox dentro
 * de la misma transacción que cambia el estado del pago. Así no puede haber "pago guardado pero evento perdido"
 * ni "evento publicado pero pago no guardado". Debezium lee el WAL de PostgreSQL y lo lleva a Kafka.
 *
 * Se hace INSERT y DELETE con SQL directo en la misma transacción: Debezium ve ambos en el WAL (usa el INSERT),
 * y la tabla no crece. Con JPA, persistir y borrar en el mismo contexto se anularía y no generaría SQL.
 *
 * El payload se serializa con el formato Confluent (byte mágico + id de esquema + Avro), de modo que los
 * consumidores lo leen con KafkaAvroDeserializer sin saber que pasó por una tabla.
 */
@Component
public class OutboxPublisher {

    public static final String AGGREGATE_TYPE = "payment";

    private final JdbcTemplate jdbc;
    private final String topic;
    private final KafkaAvroSerializer serializer = new KafkaAvroSerializer();

    public OutboxPublisher(JdbcTemplate jdbc,
                           @Value("${bank.schema-registry-url}") String schemaRegistryUrl,
                           @Value("${bank.outbox.topic:bank.payment.events}") String topic) {
        this.jdbc = jdbc;
        this.topic = topic;
        serializer.configure(Map.of(
                "schema.registry.url", schemaRegistryUrl,
                "value.subject.name.strategy", "io.confluent.kafka.serializers.subject.RecordNameStrategy",
                "auto.register.schemas", true,
                "avro.use.logical.type.converters", true), false);
    }

    @Transactional(propagation = Propagation.MANDATORY) // obliga a estar dentro de la transacción del negocio
    public void publish(SpecificRecord event, String aggregateId) {
        byte[] payload = serializer.serialize(topic, event);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO outbox (id, aggregatetype, aggregateid, type, payload) VALUES (?, ?, ?, ?, ?)",
                id, AGGREGATE_TYPE, aggregateId, event.getSchema().getFullName(), payload);
        jdbc.update("DELETE FROM outbox WHERE id = ?", id);
    }
}
