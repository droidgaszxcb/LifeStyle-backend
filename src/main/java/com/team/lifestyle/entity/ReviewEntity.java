package com.team.lifestyle.entity;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblReview")
public class ReviewEntity {

    @Id
    @SequenceGenerator(name = "seqReview", sequenceName = "seqReview", allocationSize = 1)
    @GeneratedValue(generator = "seqReview", strategy = GenerationType.SEQUENCE)
    private Long reviewId;

    private Long productId;
    private Long memberId;
    private Long orderItemId;
    private Integer rating;
    private String content;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // 리뷰 작성. productId·memberId는 Service가 주문 상품과 세션에서 채운다
    public static ReviewEntity create(Long productId, Long memberId, Long orderItemId, int rating, String content) {
        ReviewEntity review = new ReviewEntity();
        review.productId = productId;
        review.memberId = memberId;
        review.orderItemId = orderItemId;
        review.rating = rating;
        review.content = content;
        review.createdAt = now();
        review.updatedAt = review.createdAt;
        return review;
    }

    // 리뷰 수정. 트랜잭션 안에서 값만 바꾸면 JPA가 UPDATE 한다 (변경 감지)
    public void update(int rating, String content) {
        this.rating = rating;
        this.content = content;
        this.updatedAt = now();
    }

    // 초 단위까지만 저장 (응답 형식 2026-12-08T14:30:00, 명세 공통 규칙 "날짜")
    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
