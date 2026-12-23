package com.team.lifestyle.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.AdminDashboardDto;
import com.team.lifestyle.service.AdminDashboardService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 관리자 통계 대시보드. /api/admin/** 는 SecurityConfig에서 ADMIN만 (아니면 403, 비로그인 401)
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Tag(name = "관리자 - 통계", description = "통계 대시보드 (ADMIN만)")
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    @Operation(summary = "통계 대시보드",
            description = "period = today / 7d / 30d / thisMonth / lastMonth (기본 7d) 또는 from·to (2026-12-01, 종료일 포함, period와 같이 못 보냄). "
                    + "unit = day / month (기본 day, 일별은 366일·월별은 60개월까지). "
                    + "기간 기준: 신규·로그인 회원, 주문·취소 건수, 취소 안 된 결제액, 카테고리별 판매량, AI 유형별 횟수·성공률·평균 시간·토큰 합계(기록 없으면 null)·비용, 일별·월별 그래프. "
                    + "지금 기준: 전체·활성 회원, 상품·품절 수. 회원 수에 관리자는 빠진다")
    @GetMapping("/dashboard")
    public AdminDashboardDto getDashboard(
            @RequestParam(name = "period", required = false) String period,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to,
            @RequestParam(name = "unit", required = false) String unit) {
        return adminDashboardService.getDashboard(period, from, to, unit);
    }
}
