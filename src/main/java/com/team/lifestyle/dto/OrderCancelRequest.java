package com.team.lifestyle.dto;

// POST /api/orders/{orderId}/cancel 본문
//   cancelReason: CHANGE_OF_MIND / ORDER_MISTAKE / REORDER / OTHER
//   reasonDetail: OTHER일 때 필수 (최대 500자), 나머지는 선택
public record OrderCancelRequest(String cancelReason, String reasonDetail) {
}
