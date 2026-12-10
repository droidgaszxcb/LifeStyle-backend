package com.team.lifestyle.repository;

import static com.team.lifestyle.entity.QMemberEntity.memberEntity;
import static com.team.lifestyle.entity.QOrderEntity.orderEntity;
import static com.team.lifestyle.entity.QOrderItemEntity.orderItemEntity;
import static com.team.lifestyle.entity.QReviewEntity.reviewEntity;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.team.lifestyle.entity.ReviewEntity;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.enums.OrderStatus;

import lombok.RequiredArgsConstructor;

// 상품의 리뷰 목록 (리뷰 + 주문한 옵션명 + 작성자 닉네임·상태를 한 번에)
@Repository
@RequiredArgsConstructor
public class ReviewQueryRepository {

    private final JPAQueryFactory factory;

    // 리뷰 한 줄에 필요한 값 묶음
    public record ReviewRow(ReviewEntity review, String optionName, String nickname, MemberStatus memberStatus) {
    }

    public Page<ReviewRow> findByProduct(Long productId, String sort, Pageable pageable) {
        // 리뷰 → 주문 상품 → 주문, 리뷰 → 작성자를 번호로 연결. 취소된 주문의 리뷰는 제외 (명세 F-REV-01)
        BooleanExpression[] where = {
                reviewEntity.productId.eq(productId),
                orderItemEntity.orderItemId.eq(reviewEntity.orderItemId),
                orderEntity.orderId.eq(orderItemEntity.orderId),
                orderEntity.orderStatus.ne(OrderStatus.CANCELED),
                memberEntity.memberId.eq(reviewEntity.memberId)
        };

        List<ReviewRow> content = factory
                .select(Projections.constructor(ReviewRow.class,
                        reviewEntity, orderItemEntity.optionName, memberEntity.nickname, memberEntity.status))
                .from(reviewEntity, orderItemEntity, orderEntity, memberEntity)
                .where(where)
                .orderBy(orderBy(sort))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = factory
                .select(reviewEntity.count())
                .from(reviewEntity, orderItemEntity, orderEntity, memberEntity)
                .where(where)
                .fetchOne();

        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    // 리뷰 한 건 (작성·수정 직후 응답용)
    public Optional<ReviewRow> findRow(Long reviewId) {
        ReviewRow row = factory
                .select(Projections.constructor(ReviewRow.class,
                        reviewEntity, orderItemEntity.optionName, memberEntity.nickname, memberEntity.status))
                .from(reviewEntity, orderItemEntity, memberEntity)
                .where(reviewEntity.reviewId.eq(reviewId),
                        orderItemEntity.orderItemId.eq(reviewEntity.orderItemId),
                        memberEntity.memberId.eq(reviewEntity.memberId))
                .fetchOne();
        return Optional.ofNullable(row);
    }

    // 정렬: rating = 평점 높은 순, 그 밖의 값은 최신순. 같으면 번호 내림차순
    private OrderSpecifier<?>[] orderBy(String sort) {
        if ("rating".equals(sort)) {
            return new OrderSpecifier<?>[] {
                    reviewEntity.rating.desc(), reviewEntity.createdAt.desc(), reviewEntity.reviewId.desc() };
        }
        return new OrderSpecifier<?>[] { reviewEntity.createdAt.desc(), reviewEntity.reviewId.desc() };
    }
}
