package com.campusscout.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.campusscout.dto.Result;
import com.campusscout.entity.VoucherOrder;
import com.campusscout.mapper.VoucherOrderMapper;
import com.campusscout.service.IVoucherOrderService;
import com.campusscout.utils.RedisIdWorker;
import com.campusscout.utils.UserHolder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Arrays;

import static com.campusscout.utils.RedisConstants.SECKILL_ORDER_KEY;
import static com.campusscout.utils.RedisConstants.SECKILL_OUTBOX_KEY;
import static com.campusscout.utils.RedisConstants.SECKILL_STOCK_KEY;

@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder>
        implements IVoucherOrderService {

    private static final DefaultRedisScript<Long> SECKILL_SCRIPT = new DefaultRedisScript<>();

    static {
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);
    }

    private final RedisIdWorker redisIdWorker;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public VoucherOrderServiceImpl(RedisIdWorker redisIdWorker, StringRedisTemplate redis,
                                   ObjectMapper objectMapper) {
        this.redisIdWorker = redisIdWorker;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public Result seckillVoucher(Long voucherId) {
        long userId = UserHolder.getUser().getId();
        long orderId = redisIdWorker.nextId("order");
        String event = objectMapper.createObjectNode()
                .put("id", orderId)
                .put("userId", userId)
                .put("voucherId", voucherId.longValue())
                .toString();

        Long result = redis.execute(SECKILL_SCRIPT,
                Arrays.asList(SECKILL_STOCK_KEY + voucherId, SECKILL_ORDER_KEY + voucherId,
                        SECKILL_OUTBOX_KEY),
                Long.toString(userId), event, Long.toString(System.currentTimeMillis()));
        if (Long.valueOf(0).equals(result)) {
            return Result.ok(orderId);
        }
        if (Long.valueOf(1).equals(result)) {
            return Result.fail("库存不足");
        }
        if (Long.valueOf(2).equals(result)) {
            return Result.fail("不能重复下单");
        }
        return Result.fail("暂时无法受理下单");
    }
}
