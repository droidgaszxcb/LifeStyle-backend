package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.AdminMemberDetailDto;
import com.team.lifestyle.dto.AdminMemberHistoryDto;
import com.team.lifestyle.dto.AdminMemberStatusRequest;
import com.team.lifestyle.dto.AdminMemberSummaryDto;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.service.AdminMemberService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 관리자 회원 관리. /api/admin/** 는 SecurityConfig에서 ADMIN만 (아니면 403, 비로그인 401)
@RestController
@RequestMapping("/api/admin/members")
@RequiredArgsConstructor
@Tag(name = "관리자 - 회원", description = "회원 목록·상세, 정지·해제, 상태 이력 (ADMIN만)")
public class AdminMemberController {

    private final AdminMemberService adminMemberService;

    @Operation(summary = "회원 목록",
            description = "최근 가입 순. status = ACTIVE / SUSPENDED / WITHDRAWN, keyword = 회원 번호 또는 이메일·이름·닉네임 일부. "
                    + "가입 방법(provider)·가입일·마지막 로그인. 탈퇴 회원은 개인정보가 null")
    @GetMapping
    public PageResponseDto<AdminMemberSummaryDto> getMembers(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return adminMemberService.getMembers(status, keyword, page, size);
    }

    @Operation(summary = "회원 상세",
            description = "연락처·생년월일·마케팅 동의·가입 방법·마지막 로그인. 소셜 고유번호·토큰은 제외. "
                    + "정지 중이면 suspendedReason. statusChangeable = 정지·해제 버튼 표시 여부. 이 회원의 주문은 "
                    + "GET /api/admin/orders?memberId= 로. 없는 회원 404")
    @GetMapping("/{memberId}")
    public AdminMemberDetailDto getMember(@PathVariable("memberId") Long memberId) {
        return adminMemberService.getMember(memberId);
    }

    @Operation(summary = "회원 상태 변경 (정지·해제)",
            description = "{ status: ACTIVE / SUSPENDED, reason }. 정지는 reason 필수(500자까지). 정지하면 그 회원의 기존 세션은 "
                    + "다음 요청에서 끊긴다(401 MEMBER_SUSPENDED). 탈퇴 회원·관리자 계정·본인·이미 같은 상태는 409")
    @PatchMapping("/{memberId}/status")
    public AdminMemberDetailDto changeStatus(@PathVariable("memberId") Long memberId,
            @RequestBody(required = false) AdminMemberStatusRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return adminMemberService.changeStatus(user.getMemberId(), memberId, request);
    }

    @Operation(summary = "회원 상태 이력", description = "최신순. 이전·이후 상태, 사유, 처리한 관리자. 없는 회원 404")
    @GetMapping("/{memberId}/status-history")
    public List<AdminMemberHistoryDto> getStatusHistory(@PathVariable("memberId") Long memberId) {
        return adminMemberService.getStatusHistory(memberId);
    }
}
