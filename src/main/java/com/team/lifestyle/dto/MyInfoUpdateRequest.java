package com.team.lifestyle.dto;

// 내 정보 수정 요청 (F-MYP-02). 화면이 폼 전체를 보내므로 글자 칸은 모두 필수.
// marketingAgreed는 빠지면(null) 지금 값을 그대로 둔다.
// birthDate는 "2000-01-31" 문자열로 받아 서버가 직접 읽는다 (형식이 틀려도 칸별 오류로 알려 주려고)
public record MyInfoUpdateRequest(
        String email,
        String name,
        String nickname,
        String phone,
        String birthDate,
        Boolean marketingAgreed) {
}
