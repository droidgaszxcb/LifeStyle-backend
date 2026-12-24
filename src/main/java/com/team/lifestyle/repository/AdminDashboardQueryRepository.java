package com.team.lifestyle.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

// 관리자 통계 대시보드 (명세 F-ADM-13) 집계 쿼리
// 여러 테이블을 세고 더하기만 해서 엔티티를 읽지 않고 SQL로 바로 집계한다 (PostgreSQL: FILTER, date_trunc)
// 기간은 모두 [from, to) : from 이상 to 미만 (to = 마지막 날 다음 날 0시)
@Repository
public class AdminDashboardQueryRepository {

    @PersistenceContext
    private EntityManager entityManager;

    public record MemberCounts(long total, long active, long newMembers, long loggedIn) {
    }

    public record ProductCounts(long total, long onSale, long soldOut, long stopped) {
    }

    public record OrderCounts(long orderCount, long cancelCount, long paidAmount) {
    }

    public record CategoryRow(Long categoryId, String categoryName, String groupName, long quantity, long amount) {
    }

    // base = REQUEST 행 기준 / call = CALL 행 기준 (요청 행이 없는 기능은 호출 행으로 성공률을 낸다)
    public record AiRow(String featureType, long requestCount, long callCount,
            long requestCompleted, long requestFailed, Double requestSeconds,
            long callCompleted, long callFailed, Double callSeconds,
            Long totalTokens, BigDecimal cost, String costCurrency) {
    }

    // kind: M = 신규 회원, O = 주문, C = 취소, P = 결제액
    public record SeriesRow(LocalDate date, String kind, long count, long amount) {
    }

    // 회원 (관리자 제외)
    public MemberCounts members(LocalDateTime from, LocalDateTime to) {
        Object[] row = (Object[]) range(entityManager.createNativeQuery("""
                SELECT COUNT(*) FILTER (WHERE status <> 'WITHDRAWN'),
                       COUNT(*) FILTER (WHERE status = 'ACTIVE'),
                       COUNT(*) FILTER (WHERE createdAt >= :from AND createdAt < :to),
                       COUNT(*) FILTER (WHERE status <> 'WITHDRAWN' AND lastLoginAt >= :from AND lastLoginAt < :to)
                  FROM tblMember
                 WHERE role = 'USER'
                """), from, to).getSingleResult();
        return new MemberCounts(num(row[0]), num(row[1]), num(row[2]), num(row[3]));
    }

    // 상품 (지금 상태, 삭제 제외)
    public ProductCounts products() {
        Object[] row = (Object[]) entityManager.createNativeQuery("""
                SELECT COUNT(*) FILTER (WHERE saleStatus <> 'DELETED'),
                       COUNT(*) FILTER (WHERE saleStatus = 'ON_SALE'),
                       COUNT(*) FILTER (WHERE saleStatus = 'SOLD_OUT'),
                       COUNT(*) FILTER (WHERE saleStatus = 'STOPPED')
                  FROM tblProduct
                """).getSingleResult();
        return new ProductCounts(num(row[0]), num(row[1]), num(row[2]), num(row[3]));
    }

    // 주문: 들어온 주문(취소 포함), 취소된 주문(취소 시각 기준), 취소되지 않은 결제액(결제 시각 기준)
    public OrderCounts orders(LocalDateTime from, LocalDateTime to) {
        Object[] row = (Object[]) range(entityManager.createNativeQuery("""
                SELECT (SELECT COUNT(*) FROM tblOrder WHERE createdAt >= :from AND createdAt < :to),
                       (SELECT COUNT(*) FROM tblOrder
                         WHERE orderStatus = 'CANCELED' AND cancelledAt >= :from AND cancelledAt < :to),
                       (SELECT COALESCE(SUM(paymentAmount), 0) FROM tblPayment
                         WHERE paymentStatus = 'PAID' AND paidAt >= :from AND paidAt < :to)
                """), from, to).getSingleResult();
        return new OrderCounts(num(row[0]), num(row[1]), num(row[2]));
    }

    // 하위 카테고리별 판매 수량·금액 (주문 시각 기준, 취소 주문 제외). 많이 팔린 순, 같으면 카테고리 순서
    public List<CategoryRow> categorySales(LocalDateTime from, LocalDateTime to) {
        List<?> rows = range(entityManager.createNativeQuery("""
                SELECT c.categoryId, c.categoryName, g.categoryName,
                       COALESCE(SUM(s.quantity), 0), COALESCE(SUM(s.amount), 0)
                  FROM tblCategory c
                  JOIN tblCategory g ON g.categoryId = c.parentCategoryId
                  LEFT JOIN (SELECT p.categoryId, i.quantity, i.unitPrice * i.quantity AS amount
                               FROM tblOrderItem i
                               JOIN tblOrder o ON o.orderId = i.orderId
                               JOIN tblProductOption po ON po.productOptionId = i.productOptionId
                               JOIN tblProduct p ON p.productId = po.productId
                              WHERE o.orderStatus <> 'CANCELED' AND o.createdAt >= :from AND o.createdAt < :to) s
                         ON s.categoryId = c.categoryId
                 GROUP BY c.categoryId, c.categoryName, g.categoryName, g.sortOrder, c.sortOrder
                 ORDER BY 4 DESC, g.sortOrder, c.sortOrder, c.categoryId
                """), from, to).getResultList();
        return rows.stream().map(r -> (Object[]) r)
                .map(r -> new CategoryRow(num(r[0]), (String) r[1], (String) r[2], num(r[3]), num(r[4])))
                .toList();
    }

    // AI 기능 유형별 (요청 시각 기준). 처리 시간 = 종료 시각 - 요청 시각 (초)
    // 토큰(입력 + 출력)은 실제 AI 호출(CALL) 행만 더한다. 기록된 값이 하나도 없으면 SUM이 null이고, 그대로 null로 둔다 (0과 구분)
    public List<AiRow> aiUsages(LocalDateTime from, LocalDateTime to) {
        List<?> rows = range(entityManager.createNativeQuery("""
                SELECT featureType,
                       COUNT(*) FILTER (WHERE entryType = 'REQUEST'),
                       COUNT(*) FILTER (WHERE entryType = 'CALL'),
                       COUNT(*) FILTER (WHERE entryType = 'REQUEST' AND requestStatus = 'COMPLETED'),
                       COUNT(*) FILTER (WHERE entryType = 'REQUEST' AND requestStatus = 'FAILED'),
                       AVG(EXTRACT(EPOCH FROM finishedAt - requestedAt))
                           FILTER (WHERE entryType = 'REQUEST' AND requestStatus = 'COMPLETED'),
                       COUNT(*) FILTER (WHERE entryType = 'CALL' AND requestStatus = 'COMPLETED'),
                       COUNT(*) FILTER (WHERE entryType = 'CALL' AND requestStatus = 'FAILED'),
                       AVG(EXTRACT(EPOCH FROM finishedAt - requestedAt))
                           FILTER (WHERE entryType = 'CALL' AND requestStatus = 'COMPLETED'),
                       SUM(COALESCE(inputTokens, 0) + COALESCE(outputTokens, 0))
                           FILTER (WHERE entryType = 'CALL' AND (inputTokens IS NOT NULL OR outputTokens IS NOT NULL)),
                       COALESCE(SUM(estimatedCost), 0),
                       MAX(costCurrency)
                  FROM tblAiUsage
                 WHERE requestedAt >= :from AND requestedAt < :to
                 GROUP BY featureType
                 ORDER BY featureType
                """), from, to).getResultList();
        return rows.stream().map(r -> (Object[]) r)
                .map(r -> new AiRow((String) r[0], num(r[1]), num(r[2]), num(r[3]), num(r[4]), dbl(r[5]),
                        num(r[6]), num(r[7]), dbl(r[8]), lng(r[9]), decimal(r[10]), (String) r[11]))
                .toList();
    }

    // 그래프용: 날짜(일별이면 그날, 월별이면 그달 1일) × 종류별 건수·금액. 값이 있는 칸만 나온다
    public List<SeriesRow> series(LocalDateTime from, LocalDateTime to, boolean monthly) {
        String unit = monthly ? "month" : "day"; // 정해진 두 값만 SQL에 넣는다
        List<?> rows = range(entityManager.createNativeQuery("""
                SELECT CAST(date_trunc('%s', x.at) AS DATE), x.kind, COUNT(*), COALESCE(SUM(x.amount), 0)
                  FROM (SELECT createdAt AS at, 'M' AS kind, 0 AS amount FROM tblMember
                         WHERE role = 'USER' AND createdAt >= :from AND createdAt < :to
                        UNION ALL
                        SELECT createdAt, 'O', 0 FROM tblOrder WHERE createdAt >= :from AND createdAt < :to
                        UNION ALL
                        SELECT cancelledAt, 'C', 0 FROM tblOrder
                         WHERE orderStatus = 'CANCELED' AND cancelledAt >= :from AND cancelledAt < :to
                        UNION ALL
                        SELECT paidAt, 'P', paymentAmount FROM tblPayment
                         WHERE paymentStatus = 'PAID' AND paidAt >= :from AND paidAt < :to) x
                 GROUP BY 1, 2
                 ORDER BY 1, 2
                """.formatted(unit)), from, to).getResultList();
        return rows.stream().map(r -> (Object[]) r)
                .map(r -> new SeriesRow(date(r[0]), (String) r[1], num(r[2]), num(r[3])))
                .toList();
    }

    private Query range(Query query, LocalDateTime from, LocalDateTime to) {
        return query.setParameter("from", from).setParameter("to", to);
    }

    private static long num(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    private static Long lng(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static Double dbl(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }

    private static BigDecimal decimal(Object value) {
        return value instanceof BigDecimal d ? d : value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }

    private static LocalDate date(Object value) {
        return value instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) value;
    }
}
