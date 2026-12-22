package com.team.lifestyle.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.team.lifestyle.entity.MemberEntity;

// 내 정보 (F-MYP-01). 소셜 토큰·고유 ID는 내보내지 않고 어느 제공자로 가입했는지만 알려 준다
public record MyInfoDto(
        Long memberId,
        String email,
        String name,
        String nickname,
        String phone,
        LocalDate birthDate,
        boolean marketingAgreed,
        String provider,      // GOOGLE / KAKAO (연동 계정이 없으면 null)
        LocalDateTime joinedAt) {

    public static MyInfoDto of(MemberEntity member, String provider) {
        return new MyInfoDto(
                member.getMemberId(),
                member.getEmail(),
                member.getName(),
                member.getNickname(),
                member.getPhone(),
                member.getBirthDate(),
                "Y".equals(member.getMarketingAgreed()),
                provider,
                member.getCreatedAt());
    }
}
