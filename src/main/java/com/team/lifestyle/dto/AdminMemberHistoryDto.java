package com.team.lifestyle.dto;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.MemberStatus;

// 회원 상태 변경 기록 한 줄 (F-ADM-09). 처리한 관리자 번호·닉네임까지
public record AdminMemberHistoryDto(
        Long historyId,
        MemberStatus beforeStatus,
        MemberStatus afterStatus,
        String reason,
        Long adminId,
        String adminNickname,
        LocalDateTime changedAt) {
}
