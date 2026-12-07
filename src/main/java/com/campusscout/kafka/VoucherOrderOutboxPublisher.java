package com.campusscout.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.campusscout.entity.VoucherOrder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.TimeUnit;

import static com.campusscout.utils.RedisConstants.SECKILL_OUTBOX_KEY;

@Slf4j
@Component
public class VoucherOrderOutboxPublisher {

    private final StringRedisTemplate redis;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public VoucherOrderOutboxPublisher(StringRedisTemplate redis, KafkaTemplate<String, String> kafka,
                                       ObjectMapper objectMapper,
                                       @Value("${campus-scout.kafka.order-topic}") String topic) {
        this.redis = redis;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${campus-scout.kafka.outbox-delay-ms}")
    public void publishPendingOrders() {
        Set<String> events = redis.opsForZSet().range(SECKILL_OUTBOX_KEY, 0, 49);
        if (events == null) {
            return;
        }
        for (String event : events) {
            try {
                VoucherOrder order = objectMapper.readValue(event, VoucherOrder.class);
                String key = order.getVoucherId() + ":" + order.getUserId();
                kafka.send(topic, key, event).get(5, TimeUnit.SECONDS);
                // A crash before removal can cause redelivery. The consumer handles it idempotently.
                redis.opsForZSet().remove(SECKILL_OUTBOX_KEY, event);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("秒杀订单未确认发布，将保留待发送记录", e);
                return;
            }
        }
    }
}
