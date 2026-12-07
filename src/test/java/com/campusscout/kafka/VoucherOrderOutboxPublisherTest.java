package com.campusscout.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.util.concurrent.SettableListenableFuture;

import java.util.Collections;

import static com.campusscout.utils.RedisConstants.SECKILL_OUTBOX_KEY;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoucherOrderOutboxPublisherTest {

    private static final String TOPIC = "campus.seckill.orders";
    private static final String EVENT = "{\"id\":123,\"userId\":7,\"voucherId\":9}";

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ZSetOperations<String, String> outbox = mock(ZSetOperations.class);
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final VoucherOrderOutboxPublisher publisher =
            new VoucherOrderOutboxPublisher(redis, kafka, new ObjectMapper(), TOPIC);

    @BeforeEach
    void prepareOutbox() {
        when(redis.opsForZSet()).thenReturn(outbox);
        when(outbox.range(SECKILL_OUTBOX_KEY, 0, 49)).thenReturn(Collections.singleton(EVENT));
    }

    @Test
    void keepsEventWhenPublishingFails() {
        SettableListenableFuture<SendResult<String, String>> failed = new SettableListenableFuture<>();
        failed.setException(new IllegalStateException("broker unavailable"));
        when(kafka.send(TOPIC, "9:7", EVENT)).thenReturn(failed);

        publisher.publishPendingOrders();

        verify(outbox, never()).remove(SECKILL_OUTBOX_KEY, EVENT);
    }

    @Test
    void removesEventAfterBrokerAcknowledgesIt() {
        SettableListenableFuture<SendResult<String, String>> acknowledged = new SettableListenableFuture<>();
        acknowledged.set(null);
        when(kafka.send(TOPIC, "9:7", EVENT)).thenReturn(acknowledged);

        publisher.publishPendingOrders();

        verify(outbox).remove(SECKILL_OUTBOX_KEY, EVENT);
    }
}
