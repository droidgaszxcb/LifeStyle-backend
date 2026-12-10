package com.team.lifestyle.dto;

// 상품 하나의 리뷰 평균 평점과 리뷰 수
public record RatingSummaryDto(double averageRating, long reviewCount) {

    // 리뷰가 없는 상품
    public static final RatingSummaryDto EMPTY = new RatingSummaryDto(0.0, 0);

    // 평균은 소수 첫째 자리까지 (4.666 → 4.7)
    public static RatingSummaryDto of(Double average, Long count) {
        if (average == null || count == null || count == 0) {
            return EMPTY;
        }
        return new RatingSummaryDto(Math.round(average * 10) / 10.0, count);
    }
}
