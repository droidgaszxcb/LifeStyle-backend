package com.team.lifestyle.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// GET /api/admin/dashboard 응답 (명세 F-ADM-13)
// 기간 안의 숫자: 신규·로그인 회원, 주문·취소 건수, 결제액, 카테고리별 판매량, AI 이용
// 지금 기준 숫자: 전체·활성 회원, 상품·품절 수 (기간과 상관없이 오늘 상태)
public record AdminDashboardDto(
        Period period,
        Members members,
        Products products,
        Orders orders,
        List<CategorySales> categorySales,
        List<AiUsage> aiUsages,
        List<Point> series) {

    // 실제로 집계한 기간 (to 포함). unit = day / month
    public record Period(LocalDate from, LocalDate to, String unit) {
    }

    // 회원(관리자 제외). total = 탈퇴 제외 전체, active = 상태 ACTIVE, newMembers = 기간 내 가입,
    // loggedIn = 마지막 로그인이 기간 안인 회원 (DB에 마지막 로그인 시각만 있어서, 지난 기간은 그 뒤에 또 로그인한 회원이 빠진다)
    public record Members(long total, long active, long newMembers, long loggedIn) {
    }

    // 상품(삭제 제외)과 판매 상태별 수
    public record Products(long total, long onSale, long soldOut, long stopped) {
    }

    // orderCount = 기간 내 주문(취소 포함), cancelCount = 기간 내 취소된 주문, paidAmount = 기간 내 결제 중 취소되지 않은 금액
    public record Orders(long orderCount, long cancelCount, long paidAmount) {
    }

    // 하위 카테고리별 판매량 (기간 내 주문, 취소 제외). 판매가 없는 카테고리도 0으로 나온다
    public record CategorySales(Long categoryId, String categoryName, String groupName, long quantity, long amount) {
    }

    // AI 기능 유형별 (요청 시각 기준). requestCount = 회원 요청 수, callCount = 외부 AI 호출 수,
    // successRate = 끝난 요청 중 성공 % (끝난 요청이 없으면 null), averageSeconds = 성공한 요청의 평균 처리 시간(초),
    // totalTokens = 입력 + 출력 토큰 합계 (토큰 기록이 하나도 없으면 null → 화면에서 0과 구분),
    // cost = 예상 비용 합계, costCurrency = 비용 통화 (지금은 비용을 저장하는 기능이 없어서 0)
    public record AiUsage(String featureType, long requestCount, long callCount, Double successRate,
            Double averageSeconds, Long totalTokens, BigDecimal cost, String costCurrency) {
    }

    // 그래프 한 칸. date = 그날 (월별이면 그달 1일). 값이 없는 칸도 0으로 채운다
    public record Point(LocalDate date, long newMembers, long orderCount, long cancelCount, long paidAmount) {
    }
}
