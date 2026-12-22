package com.team.lifestyle.dto;

// PATCH /api/admin/members/{memberId}/status 본문
//   status: ACTIVE(정지 해제) / SUSPENDED(정지). 탈퇴는 회원 본인만
//   reason: 정지면 필수 (최대 500자), 해제는 선택
public record AdminMemberStatusRequest(String status, String reason) {
}
