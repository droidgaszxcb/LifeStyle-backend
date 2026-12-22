package com.team.lifestyle.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.enums.OrderStatus;

// 관리자 주문 목록의 주문 하나 (F-ADM-10). 회원 주문 내역과 같은 모양 + 주문자
public record AdminOrderSummaryDto(
        Long orderId,
        LocalDateTime createdAt,
        OrderStatus orderStatus,
        Long totalAmount,
        int itemCount,
        List<OrderItemDto> items,
        AdminOrdererDto orderer) {

    public static AdminOrderSummaryDto of(OrderEntity order, List<OrderItemDto> items, AdminOrdererDto orderer) {
        return new AdminOrderSummaryDto(order.getOrderId(), order.getCreatedAt(), order.getOrderStatus(),
                order.getTotalAmount(), items.size(), items, orderer);
    }
}
