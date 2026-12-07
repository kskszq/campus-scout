package com.campusscout.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.kafka.ConcurrentKafkaListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.SeekToCurrentErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;

import java.util.Collections;

@Configuration
@EnableScheduling
public class VoucherOrderKafkaConfig {

    @Bean
    public NewTopic voucherOrderTopic(@Value("${campus-scout.kafka.order-topic}") String topic,
                                     @Value("${campus-scout.kafka.order-replicas}") int replicas) {
        return TopicBuilder.name(topic).partitions(3).replicas(replicas).build();
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<Object, Object> voucherOrderListenerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<Object, Object> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        configurer.configure(factory, consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);

        // Retain failed order messages until the database write can complete.
        SeekToCurrentErrorHandler errorHandler =
                new SeekToCurrentErrorHandler(new FixedBackOff(1000L, FixedBackOff.UNLIMITED_ATTEMPTS));
        errorHandler.setClassifications(Collections.emptyMap(), true);
        factory.setErrorHandler(errorHandler);
        return factory;
    }
}
