package com.team.lifestyle.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.enums.OrderStatus;

// 주문 내역(마이페이지)의 주문 하나
// cancelable: 주문 완료(ORDERED) 상태에만 취소 버튼을 보여 준다 (명세 F-MYP-03, F-ORD-05)
public record OrderSummaryDto(
        Long orderId,
        LocalDateTime createdAt,
        OrderStatus orderStatus,
        Long totalAmount,
        int itemCount,
        List<OrderItemDto> items,
        boolean cancelable) {

    public static OrderSummaryDto from(OrderEntity order, List<OrderItemDto> items) {
        return new OrderSummaryDto(
                order.getOrderId(),
                order.getCreatedAt(),
                order.getOrderStatus(),
                order.getTotalAmount(),
                items.size(),
                items,
                order.getOrderStatus() == OrderStatus.ORDERED);
    }
}
