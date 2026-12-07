package com.campusscout.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.campusscout.entity.VoucherOrder;
import com.campusscout.service.ISeckillVoucherService;
import com.campusscout.service.IVoucherOrderService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class VoucherOrderConsumer {

    private final ObjectMapper objectMapper;
    private final IVoucherOrderService voucherOrderService;
    private final ISeckillVoucherService seckillVoucherService;

    public VoucherOrderConsumer(ObjectMapper objectMapper, IVoucherOrderService voucherOrderService,
                                ISeckillVoucherService seckillVoucherService) {
        this.objectMapper = objectMapper;
        this.voucherOrderService = voucherOrderService;
        this.seckillVoucherService = seckillVoucherService;
    }

    @KafkaListener(topics = "${campus-scout.kafka.order-topic}", containerFactory = "voucherOrderListenerFactory")
    @Transactional
    public void consume(String payload) throws JsonProcessingException {
        VoucherOrder event = objectMapper.readValue(payload, VoucherOrder.class);
        if (event.getId() == null || event.getUserId() == null || event.getVoucherId() == null) {
            throw new IllegalArgumentException("秒杀订单消息缺少订单、用户或优惠券 ID");
        }

        int existingOrders = voucherOrderService.lambdaQuery()
                .eq(VoucherOrder::getUserId, event.getUserId())
                .eq(VoucherOrder::getVoucherId, event.getVoucherId())
                .count();
        if (existingOrders > 0) {
            return;
        }

        boolean deducted = seckillVoucherService.update()
                .setSql("stock = stock - 1")
                .eq("voucher_id", event.getVoucherId())
                .gt("stock", 0)
                .update();
        if (!deducted) {
            throw new IllegalStateException("MySQL 库存扣减失败，秒杀订单 ID: " + event.getId());
        }

        VoucherOrder order = new VoucherOrder()
                .setId(event.getId())
                .setUserId(event.getUserId())
                .setVoucherId(event.getVoucherId());
        if (!voucherOrderService.save(order)) {
            throw new IllegalStateException("秒杀订单保存失败，订单 ID: " + event.getId());
        }
    }
}
