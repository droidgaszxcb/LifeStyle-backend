package com.team.lifestyle.dto;

// PATCH /api/admin/orders/{orderId}/status 본문
//   orderStatus: 바꿀 상태 = 지금 상태의 바로 다음 단계 (PREPARING / SHIPPING / DELIVERED). 취소는 취소 API로
//   "다음으로"가 아니라 목표 상태를 보내게 해서, 버튼을 두 번 눌러도 두 단계가 넘어가지 않는다
public record AdminOrderStatusRequest(String orderStatus) {
}
