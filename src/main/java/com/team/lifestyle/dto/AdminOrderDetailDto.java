package com.team.lifestyle.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.team.lifestyle.enums.OrderStatus;

// 관리자 주문 상세 (F-ADM-10)
//   nextStatus: "다음 단계로" 버튼에 쓸 상태 (배송 완료·취소면 null → 버튼 숨김)
//   cancelable: 주문 완료·배송 준비일 때만 true (관리자 취소, F-ADM-12)
// 배송지·결제·취소 정보는 회원 주문 상세와 같은 모양을 그대로 쓴다
public record AdminOrderDetailDto(
        Long orderId,
        LocalDateTime createdAt,
        OrderStatus orderStatus,
        Long totalAmount,
        OrderStatus nextStatus,
        boolean cancelable,
        AdminOrdererDto orderer,
        List<OrderItemDto> items,
        OrderDetailDto.Shipping shipping,
        OrderDetailDto.Payment payment,
        OrderDetailDto.Cancel cancel) {
}
