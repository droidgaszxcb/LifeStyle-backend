package com.team.lifestyle.dto;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderStatus;

// 관리자 주문 상태 이력 한 줄 (F-ADM-10). 회원 화면과 달리 누가 바꿨는지(actorId·닉네임)와 취소 사유까지 보여 준다
//   beforeStatus: 처음 주문(결제)한 줄은 null
public record AdminOrderHistoryDto(
        Long historyId,
        OrderStatus beforeStatus,
        OrderStatus afterStatus,
        Long actorId,
        MemberRole actorRole,
        String actorNickname,
        String cancelReason,
        String reasonDetail,
        LocalDateTime changedAt) {
}
