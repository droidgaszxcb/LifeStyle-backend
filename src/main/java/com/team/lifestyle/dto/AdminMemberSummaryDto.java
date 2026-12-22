package com.team.lifestyle.dto;

import java.time.LocalDateTime;

import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;

// 관리자 회원 목록의 회원 하나 (F-ADM-08)
//   provider: 가입한 소셜 (KAKAO / GOOGLE). 탈퇴하면 소셜 연결을 지워서 null
//   탈퇴 회원은 개인정보가 비워져 있어서 이메일·이름·닉네임이 null
public record AdminMemberSummaryDto(
        Long memberId,
        String nickname,
        String name,
        String email,
        String provider,
        MemberRole role,
        MemberStatus status,
        LocalDateTime joinedAt,
        LocalDateTime lastLoginAt) {

    public static AdminMemberSummaryDto of(MemberEntity member, String provider) {
        return new AdminMemberSummaryDto(member.getMemberId(), member.getNickname(), member.getName(),
                member.getEmail(), provider, member.getRole(), member.getStatus(), member.getCreatedAt(),
                member.getLastLoginAt());
    }
}
