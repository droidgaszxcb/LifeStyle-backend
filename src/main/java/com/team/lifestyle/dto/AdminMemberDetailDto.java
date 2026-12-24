package com.team.lifestyle.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;

// 관리자 회원 상세 (F-ADM-08). 소셜 계정 고유번호·토큰은 넣지 않는다 (가입 방법만)
//   suspendedReason: 정지 상태일 때 가장 최근 정지 사유 (아니면 null)
//   statusChangeable: 활성·정지인 일반 회원만 true (탈퇴 회원·관리자는 false → 버튼 숨김)
public record AdminMemberDetailDto(
        Long memberId,
        String nickname,
        String name,
        String email,
        String phone,
        LocalDate birthDate,
        boolean marketingAgreed,
        String provider,
        MemberRole role,
        MemberStatus status,
        String suspendedReason,
        boolean statusChangeable,
        LocalDateTime joinedAt,
        LocalDateTime lastLoginAt,
        LocalDateTime withdrawnAt) {

    public static AdminMemberDetailDto of(MemberEntity member, String provider, String suspendedReason,
            boolean statusChangeable) {
        return new AdminMemberDetailDto(member.getMemberId(), member.getNickname(), member.getName(),
                member.getEmail(), member.getPhone(), member.getBirthDate(), "Y".equals(member.getMarketingAgreed()),
                provider, member.getRole(), member.getStatus(), suspendedReason, statusChangeable,
                member.getCreatedAt(), member.getLastLoginAt(), member.getWithdrawnAt());
    }
}
