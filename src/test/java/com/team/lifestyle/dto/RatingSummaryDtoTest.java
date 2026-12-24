package com.team.lifestyle.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RatingSummaryDtoTest {

    @Test
    @DisplayName("평균 평점은 소수 첫째 자리까지 반올림한다")
    void roundsToOneDecimal() {
        assertEquals(4.7, RatingSummaryDto.of(4.666, 3L).averageRating());
        assertEquals(4.3, RatingSummaryDto.of(4.25, 4L).averageRating());
        assertEquals(3L, RatingSummaryDto.of(4.666, 3L).reviewCount());
    }

    @Test
    @DisplayName("리뷰가 없으면 0.0점 / 0개다")
    void emptyWhenNoReview() {
        assertSame(RatingSummaryDto.EMPTY, RatingSummaryDto.of(null, null));
        assertSame(RatingSummaryDto.EMPTY, RatingSummaryDto.of(null, 0L));
        assertEquals(0.0, RatingSummaryDto.EMPTY.averageRating());
        assertEquals(0L, RatingSummaryDto.EMPTY.reviewCount());
    }
}
