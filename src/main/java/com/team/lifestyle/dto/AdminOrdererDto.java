package com.team.lifestyle.dto;

import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.enums.MemberStatus;

// 관리자 화면의 주문자. 탈퇴한 회원은 개인정보가 비워져 있어서 닉네임·이름·이메일이 null
public record AdminOrdererDto(
        Long memberId,
        String nickname,
        String name,
        String email,
        MemberStatus memberStatus) {

    public static AdminOrdererDto of(MemberEntity member) {
        return new AdminOrdererDto(member.getMemberId(), member.getNickname(), member.getName(), member.getEmail(),
                member.getStatus());
    }
}
