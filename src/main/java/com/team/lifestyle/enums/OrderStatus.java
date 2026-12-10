package com.team.lifestyle.enums;

// 주문 상태: 주문 완료 → 상품 준비 → 배송 중 → 배송 완료, 또는 취소
public enum OrderStatus {
    ORDERED,
    PREPARING,
    SHIPPING,
    DELIVERED,
    CANCELED
}
