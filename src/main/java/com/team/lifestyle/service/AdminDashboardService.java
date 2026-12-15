package com.team.lifestyle.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AdminDashboardDto;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AdminDashboardQueryRepository;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.AiRow;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.SeriesRow;

import lombok.RequiredArgsConstructor;

// 관리자 통계 대시보드 (명세 F-ADM-13)
// 기간: period = today / 7d / 30d / thisMonth / lastMonth, 또는 from·to(날짜, 종료일 포함). 둘 다 없으면 최근 7일
// unit = day(일별) / month(월별). 날짜는 서버 시각 기준 (DB 시각을 저장할 때와 같은 기준)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDashboardService {

    // 그래프 칸이 너무 많아지지 않게: 일별은 1년(366일), 월별은 5년(60달)까지
    private static final int MAX_DAYS = 366;
    private static final int MAX_MONTHS = 60;

    private final AdminDashboardQueryRepository dashboardRepository;

    public AdminDashboardDto getDashboard(String period, String from, String to, String unit) {
        return getDashboard(period, from, to, unit, LocalDate.now());
    }

    // today를 받는 쪽은 테스트용 (날짜가 바뀌어도 같은 결과)
    AdminDashboardDto getDashboard(String period, String from, String to, String unit, LocalDate today) {
        // 1) 입력 검사 → 집계할 날짜 범위 [start, end] (end 포함)
        boolean monthly = parseUnit(unit);
        LocalDate[] range = range(period, from, to, today);
        LocalDate start = range[0];
        LocalDate end = range[1];
        if (!monthly && ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "to", "일별 통계는 " + MAX_DAYS + "일까지 볼 수 있습니다. 월별로 바꿔 주세요.");
        }
        if (monthly && ChronoUnit.MONTHS.between(start.withDayOfMonth(1), end.withDayOfMonth(1)) + 1 > MAX_MONTHS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "to", "월별 통계는 " + MAX_MONTHS + "개월까지 볼 수 있습니다.");
        }

        // 2) 집계. 마지막 날 하루 전체가 들어가도록 "다음 날 0시 미만"
        var fromTime = start.atStartOfDay();
        var toTime = end.plusDays(1).atStartOfDay();
        var members = dashboardRepository.members(fromTime, toTime);
        var products = dashboardRepository.products();
        var orders = dashboardRepository.orders(fromTime, toTime);

        return new AdminDashboardDto(
                new AdminDashboardDto.Period(start, end, monthly ? "month" : "day"),
                new AdminDashboardDto.Members(members.total(), members.active(), members.newMembers(), members.loggedIn()),
                new AdminDashboardDto.Products(products.total(), products.onSale(), products.soldOut(), products.stopped()),
                new AdminDashboardDto.Orders(orders.orderCount(), orders.cancelCount(), orders.paidAmount()),
                dashboardRepository.categorySales(fromTime, toTime).stream()
                        .map(c -> new AdminDashboardDto.CategorySales(c.categoryId(), c.categoryName(), c.groupName(),
                                c.quantity(), c.amount()))
                        .toList(),
                dashboardRepository.aiUsages(fromTime, toTime).stream().map(this::aiUsage).toList(),
                series(dashboardRepository.series(fromTime, toTime, monthly), start, end, monthly));
    }

    // 기간 정하기. 직접 지정(from·to)과 period를 같이 보내면 어느 쪽인지 몰라서 400
    private LocalDate[] range(String period, String from, String to, LocalDate today) {
        boolean custom = !isBlank(from) || !isBlank(to);
        if (custom && !isBlank(period)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "period", "기간은 period 또는 from·to 중 하나로만 보내 주세요.");
        }
        if (custom) {
            LocalDate start = parseDate("from", from);
            LocalDate end = parseDate("to", to);
            if (start.isAfter(end)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "from", "시작일이 종료일보다 늦습니다.");
            }
            return new LocalDate[] { start, end };
        }
        String value = isBlank(period) ? "7d" : period.strip();
        return switch (value) {
            case "today" -> new LocalDate[] { today, today };
            case "7d" -> new LocalDate[] { today.minusDays(6), today };
            case "30d" -> new LocalDate[] { today.minusDays(29), today };
            case "thisMonth" -> new LocalDate[] { today.withDayOfMonth(1), today };
            case "lastMonth" -> {
                LocalDate first = today.withDayOfMonth(1).minusMonths(1);
                yield new LocalDate[] { first, first.plusMonths(1).minusDays(1) };
            }
            default -> throw new BusinessException(ErrorCode.INVALID_INPUT, "period",
                    "기간은 today / 7d / 30d / thisMonth / lastMonth 중 하나로 보내 주세요.");
        };
    }

    private boolean parseUnit(String unit) {
        if (isBlank(unit) || unit.strip().equals("day")) {
            return false;
        }
        if (unit.strip().equals("month")) {
            return true;
        }
        throw new BusinessException(ErrorCode.INVALID_INPUT, "unit", "집계 단위는 day 또는 month로 보내 주세요.");
    }

    private LocalDate parseDate(String field, String value) {
        if (isBlank(value)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, field, "직접 지정할 때는 시작일과 종료일을 모두 보내 주세요.");
        }
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, field, "날짜는 2026-12-01 형식으로 입력해 주세요.");
        }
    }

    // 요청 행이 있으면 요청 기준(회원이 본 결과), 없으면 호출 기준(예: 요청 행 없이 호출만 남기는 기능)으로 성공률·평균 시간
    private AdminDashboardDto.AiUsage aiUsage(AiRow row) {
        boolean byRequest = row.requestCount() > 0;
        long completed = byRequest ? row.requestCompleted() : row.callCompleted();
        long failed = byRequest ? row.requestFailed() : row.callFailed();
        Double seconds = byRequest ? row.requestSeconds() : row.callSeconds();
        Double successRate = completed + failed == 0 ? null : round1(completed * 100.0 / (completed + failed));
        return new AdminDashboardDto.AiUsage(row.featureType(), row.requestCount(), row.callCount(), successRate,
                seconds == null ? null : round1(seconds), row.cost(), row.costCurrency());
    }

    // DB는 값이 있는 칸만 주므로, 기간의 모든 날(달)을 만들고 빈칸은 0으로 채운다
    private List<AdminDashboardDto.Point> series(List<SeriesRow> rows, LocalDate start, LocalDate end, boolean monthly) {
        Map<LocalDate, long[]> values = new HashMap<>(); // [신규 회원, 주문, 취소, 결제액]
        for (SeriesRow row : rows) {
            long[] v = values.computeIfAbsent(row.date(), d -> new long[4]);
            switch (row.kind()) {
                case "M" -> v[0] = row.count();
                case "O" -> v[1] = row.count();
                case "C" -> v[2] = row.count();
                case "P" -> v[3] = row.amount();
                default -> { }
            }
        }
        List<AdminDashboardDto.Point> points = new ArrayList<>();
        LocalDate last = monthly ? end.withDayOfMonth(1) : end;
        for (LocalDate d = monthly ? start.withDayOfMonth(1) : start; !d.isAfter(last); d = monthly ? d.plusMonths(1) : d.plusDays(1)) {
            long[] v = values.getOrDefault(d, new long[4]);
            points.add(new AdminDashboardDto.Point(d, v[0], v[1], v[2], v[3]));
        }
        return points;
    }

    private static Double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
