package com.campusscout.controller;

import com.campusscout.dto.Result;
import com.campusscout.entity.Shop;
import com.campusscout.mapper.CustomerAssistantMapper;
import com.campusscout.service.IShopService;
import com.campusscout.utils.UserHolder;
import lombok.Data;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/customer-assistant")
public class CustomerAssistantController {
    private static final ZoneId VISIT_TIME_ZONE = ZoneId.of("Asia/Shanghai");

    private final CustomerAssistantMapper mapper;
    private final IShopService shops;

    public CustomerAssistantController(CustomerAssistantMapper mapper, IShopService shops) {
        this.mapper = mapper;
        this.shops = shops;
    }

    @GetMapping("/vouchers")
    public Result myVouchers() {
        return Result.ok(mapper.findMyVouchers(UserHolder.getUser().getId()));
    }

    @GetMapping("/appointments")
    public Result myAppointments() {
        return Result.ok(mapper.findMyAppointments(UserHolder.getUser().getId()));
    }

    @PostMapping("/appointments")
    public Result createAppointment(@RequestBody AppointmentRequest request) {
        if (request.getRequestId() == null || request.getShopId() == null || request.getShopId() <= 0
                || request.getVisitAt() == null) {
            return Result.fail("预约信息不完整");
        }
        Long userId = UserHolder.getUser().getId();
        String requestId = request.getRequestId().toString();
        Map<String, Object> existing = mapper.findAppointment(userId, requestId);
        if (existing != null) {
            return Result.ok(existing);
        }
        LocalDateTime visitAt = request.getVisitAt();
        LocalDateTime now = LocalDateTime.now(VISIT_TIME_ZONE);
        if (!visitAt.isAfter(now) || visitAt.isAfter(now.plusDays(90))) {
            return Result.fail("预约时间须在未来 90 天内（北京时间）");
        }
        Shop shop = shops.getById(request.getShopId());
        if (shop == null) {
            return Result.fail("未找到该商家");
        }
        mapper.createAppointment(userId, shop.getId(), shop.getName(), visitAt, requestId);
        return Result.ok(mapper.findAppointment(userId, requestId));
    }

    @Data
    public static class AppointmentRequest {
        private UUID requestId;
        private Long shopId;
        private LocalDateTime visitAt;
    }
}
