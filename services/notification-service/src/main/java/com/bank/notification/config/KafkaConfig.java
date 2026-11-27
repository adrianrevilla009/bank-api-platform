package com.bank.notification.config;

import io.confluent.kafka.serializers.KafkaAvroSerializer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

@Configuration
public class KafkaConfig {

    /**
     * Reintentos con espera creciente y, agotados, el mensaje va a un topic de mensajes muertos (DLT)
     * en lugar de bloquear la partición. Un mensaje venenoso no debe parar el consumo.
     * Dos plantillas: bytes crudos (no se pudo deserializar) y objetos Avro (falló el procesamiento).
     */
    @Bean
    DefaultErrorHandler errorHandler(KafkaProperties properties) {
        Map<String, Object> base = new LinkedHashMap<>(properties.buildProducerProperties(null));
        base.put("key.serializer", StringSerializer.class);

        Map<String, Object> raw = new LinkedHashMap<>(base);
        raw.put("value.serializer", ByteArraySerializer.class);
        Map<String, Object> avro = new LinkedHashMap<>(base);
        avro.put("value.serializer", KafkaAvroSerializer.class);
        avro.put("auto.register.schemas", false);
        avro.put("value.subject.name.strategy", "io.confluent.kafka.serializers.subject.RecordNameStrategy");

        Map<Class<?>, KafkaOperations<?, ?>> templates = new LinkedHashMap<>();
        templates.put(byte[].class, new KafkaTemplate<>(new DefaultKafkaProducerFactory<String, byte[]>(raw)));
        templates.put(Object.class, new KafkaTemplate<>(new DefaultKafkaProducerFactory<String, Object>(avro)));

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(templates,
                (record, ex) -> new TopicPartition(record.topic() + ".notification.DLT", -1));
        ExponentialBackOff backOff = new ExponentialBackOff(500, 2.0);
        backOff.setMaxElapsedTime(10_000);
        return new DefaultErrorHandler(recoverer, backOff);
    }
}
