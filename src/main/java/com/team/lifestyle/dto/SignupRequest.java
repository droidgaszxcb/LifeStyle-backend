package com.team.lifestyle.dto;

// 회원가입(추가 정보 입력) 요청. 소셜 계정 정보(제공자·식별값)는 받지 않고 서버가 세션에서 꺼낸다
// birthDate는 "2000-01-31" 문자열로 받아 서버가 직접 읽는다 (형식이 틀려도 칸별 오류로 알려 주려고)
public record SignupRequest(
        String email,
        String name,
        String nickname,
        String phone,
        String birthDate,
        Boolean termsAgreed,
        Boolean privacyAgreed,
        Boolean marketingAgreed) {
}
