package com.team.lifestyle.enums;

// 주문 상태: 주문 완료 → 상품 준비 → 배송 중 → 배송 완료, 또는 취소
public enum OrderStatus {
    ORDERED,
    PREPARING,
    SHIPPING,
    DELIVERED,
    CANCELED;

    // 배송 순서의 다음 단계 (관리자 배송 상태 변경, F-ADM-11). 배송 완료·취소는 다음이 없어서 null
    public OrderStatus next() {
        return switch (this) {
            case ORDERED -> PREPARING;
            case PREPARING -> SHIPPING;
            case SHIPPING -> DELIVERED;
            case DELIVERED, CANCELED -> null;
        };
    }
}
