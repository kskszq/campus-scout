package com.campusscout.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface CustomerAssistantMapper {
    String APPOINTMENT_FIELDS = "SELECT a.id, a.shop_id AS shopId, a.shop_name AS shopName, "
            + "DATE_FORMAT(a.visit_at, '%Y-%m-%dT%H:%i:%s') AS visitAt, a.status "
            + "FROM tb_visit_appointment a WHERE a.user_id = #{userId} ";

    @Select("SELECT v.id AS voucherId, v.title, v.sub_title AS subTitle, v.rules, "
            + "v.shop_id AS shopId, s.name AS shopName, v.pay_value AS payValue, "
            + "v.actual_value AS actualValue, o.status AS orderStatus "
            + "FROM tb_voucher_order o JOIN tb_voucher v ON v.id = o.voucher_id "
            + "LEFT JOIN tb_shop s ON s.id = v.shop_id "
            + "WHERE o.user_id = #{userId} ORDER BY o.create_time DESC, o.id DESC LIMIT 10")
    List<Map<String, Object>> findMyVouchers(@Param("userId") Long userId);

    @Select(APPOINTMENT_FIELDS + "ORDER BY a.visit_at DESC, a.id DESC LIMIT 10")
    List<Map<String, Object>> findMyAppointments(@Param("userId") Long userId);

    @Select(APPOINTMENT_FIELDS + "AND a.request_id = #{requestId}")
    Map<String, Object> findAppointment(@Param("userId") Long userId, @Param("requestId") String requestId);

    @Insert("INSERT INTO tb_visit_appointment (user_id, shop_id, shop_name, visit_at, request_id) "
            + "VALUES (#{userId}, #{shopId}, #{shopName}, #{visitAt}, #{requestId}) "
            + "ON DUPLICATE KEY UPDATE id = id")
    void createAppointment(@Param("userId") Long userId, @Param("shopId") Long shopId,
                           @Param("shopName") String shopName, @Param("visitAt") LocalDateTime visitAt,
                           @Param("requestId") String requestId);
}
