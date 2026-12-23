package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.team.lifestyle.dto.AdminDashboardDto;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AdminDashboardQueryRepository;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.AiRow;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.MemberCounts;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.OrderCounts;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.ProductCounts;
import com.team.lifestyle.repository.AdminDashboardQueryRepository.SeriesRow;

// 기간 계산·입력 검사·빈칸 채우기·성공률 계산 (집계 SQL은 실제 DB로 따로 확인)
class AdminDashboardServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    private final AdminDashboardQueryRepository repository = mock(AdminDashboardQueryRepository.class);
    private final AdminDashboardService service = new AdminDashboardService(repository);

    @BeforeEach
    void setUp() {
        when(repository.members(any(), any())).thenReturn(new MemberCounts(50, 49, 3, 20));
        when(repository.products()).thenReturn(new ProductCounts(224, 222, 1, 1));
        when(repository.orders(any(), any())).thenReturn(new OrderCounts(5, 1, 120000));
        when(repository.categorySales(any(), any())).thenReturn(List.of());
        when(repository.aiUsages(any(), any())).thenReturn(List.of());
        when(repository.series(any(), any(), anyBoolean())).thenReturn(List.of());
    }

    private AdminDashboardDto.Period period(String period, String from, String to, String unit) {
        return service.getDashboard(period, from, to, unit, TODAY).period();
    }

    @Test
    @DisplayName("기간: 기본 최근 7일, today·30d·thisMonth·lastMonth·직접 지정 (종료일 포함)")
    void periods() {
        assertEquals(new AdminDashboardDto.Period(LocalDate.of(2026, 12, 9), TODAY, "day"), period(null, null, null, null));
        assertEquals(new AdminDashboardDto.Period(TODAY, TODAY, "day"), period("today", null, null, null));
        assertEquals(LocalDate.of(2026, 11, 16), period("30d", null, null, null).from());
        assertEquals(new AdminDashboardDto.Period(LocalDate.of(2026, 12, 1), TODAY, "month"), period("thisMonth", null, null, "month"));
        assertEquals(new AdminDashboardDto.Period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), "day"),
                period("lastMonth", null, null, ""));
        assertEquals(new AdminDashboardDto.Period(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), "day"),
                service.getDashboard("lastMonth", null, null, null, LocalDate.of(2026, 2, 10)).period());
        assertEquals(new AdminDashboardDto.Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), "day"),
                period(null, "2026-12-01", " 2026-12-03 ", null));

        // 마지막 날 하루 전체: 12-03 → 12-04 0시 미만
        verify(repository).orders(LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 4, 0, 0));
    }

    @Test
    @DisplayName("입력 오류 400: 모르는 기간·단위, period와 from 같이, 한쪽 날짜만, 날짜 형식, 시작>종료, 일별 366일·월별 60개월 초과")
    void invalid() {
        assertField("period", "week", null, null, null);
        assertField("unit", null, null, null, "year");
        assertField("period", "7d", "2026-12-01", "2026-12-02", null);
        assertField("to", null, "2026-12-01", null, null);
        assertField("from", null, "12/01", "2026-12-02", null);
        assertField("from", null, "2026-12-03", "2026-12-02", null);
        assertField("to", null, "2025-12-14", "2026-12-15", null); // 367일
        assertField("to", null, "2021-12-01", "2026-12-31", "month"); // 61개월
        verifyNoInteractions(repository);

        // 경계: 일별 366일, 월별 60개월은 된다
        assertEquals(366, service.getDashboard(null, "2025-12-16", "2026-12-16", null, TODAY).series().size());
        assertEquals(60, service.getDashboard(null, "2022-01-15", "2026-12-01", "month", TODAY).series().size());
    }

    private void assertField(String field, String period, String from, String to, String unit) {
        BusinessException e = assertThrows(BusinessException.class, () -> service.getDashboard(period, from, to, unit, TODAY));
        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(field, e.getErrors().get(0).field());
    }

    @Test
    @DisplayName("그래프: 기간의 모든 날을 만들고 값이 없는 날은 0. 월별은 그달 1일로")
    void series() {
        when(repository.series(any(), any(), anyBoolean())).thenReturn(List.of(
                new SeriesRow(LocalDate.of(2026, 12, 10), "M", 2, 0),
                new SeriesRow(LocalDate.of(2026, 12, 10), "P", 3, 150000),
                new SeriesRow(LocalDate.of(2026, 12, 12), "O", 4, 0),
                new SeriesRow(LocalDate.of(2026, 12, 12), "C", 1, 0)));

        List<AdminDashboardDto.Point> points = service.getDashboard("7d", null, null, null, TODAY).series();
        assertEquals(7, points.size());
        assertEquals(new AdminDashboardDto.Point(LocalDate.of(2026, 12, 9), 0, 0, 0, 0), points.get(0));
        assertEquals(new AdminDashboardDto.Point(LocalDate.of(2026, 12, 10), 2, 0, 0, 150000), points.get(1));
        assertEquals(new AdminDashboardDto.Point(LocalDate.of(2026, 12, 12), 0, 4, 1, 0), points.get(3));
        assertEquals(TODAY, points.get(6).date());

        List<AdminDashboardDto.Point> months = service.getDashboard(null, "2026-10-20", "2026-12-05", "month", TODAY).series();
        assertEquals(List.of(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)),
                months.stream().map(AdminDashboardDto.Point::date).toList());
        verify(repository).series(LocalDateTime.of(2026, 10, 20, 0, 0), LocalDateTime.of(2026, 12, 6, 0, 0), true);
    }

    @Test
    @DisplayName("AI: 끝난 요청 중 성공 %, 요청 행이 없는 기능은 호출 행 기준, 끝난 게 없으면 null")
    void aiUsage() {
        when(repository.aiUsages(any(), any())).thenReturn(List.of(
                new AiRow("FITTING", 3, 4, 2, 1, 12.345, 3, 1, 9.0, 5700L, new BigDecimal("0.30000000"), "USD"),
                new AiRow("EMBEDDING", 0, 5, 0, 0, null, 4, 1, 0.84, 800L, new BigDecimal("0.00010000"), "USD"),
                new AiRow("AI_SEARCH", 2, 0, 0, 0, null, 0, 0, null, null, BigDecimal.ZERO, null)));

        List<AdminDashboardDto.AiUsage> ai = service.getDashboard(null, null, null, null, TODAY).aiUsages();
        assertEquals(new AdminDashboardDto.AiUsage("FITTING", 3, 4, 66.7, 12.3, 5700L,
                new BigDecimal("0.30000000"), "USD"), ai.get(0));
        assertEquals(List.of(80.0, 0.8), List.of(ai.get(1).successRate(), ai.get(1).averageSeconds()));
        assertNull(ai.get(2).successRate()); // 아직 처리 중인 요청만 있음
        assertNull(ai.get(2).averageSeconds());
        assertNull(ai.get(2).totalTokens()); // 토큰 기록이 없으면 0이 아니라 null
    }

    @Test
    @DisplayName("회원·상품·주문·카테고리 숫자는 저장소 값 그대로")
    void counts() {
        when(repository.categorySales(any(), any())).thenReturn(List.of(
                new AdminDashboardQueryRepository.CategoryRow(4L, "티셔츠", "의류", 7, 210000)));

        AdminDashboardDto dto = service.getDashboard("today", null, null, null, TODAY);
        assertEquals(new AdminDashboardDto.Members(50, 49, 3, 20), dto.members());
        assertEquals(new AdminDashboardDto.Products(224, 222, 1, 1), dto.products());
        assertEquals(new AdminDashboardDto.Orders(5, 1, 120000), dto.orders());
        assertEquals(List.of(new AdminDashboardDto.CategorySales(4L, "티셔츠", "의류", 7, 210000)), dto.categorySales());
    }
}
