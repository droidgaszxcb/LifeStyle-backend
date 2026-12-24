package com.team.lifestyle.repository;

import static com.team.lifestyle.entity.QMemberEntity.memberEntity;
import static com.team.lifestyle.entity.QOrderEntity.orderEntity;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.enums.OrderStatus;

import lombok.RequiredArgsConstructor;

// 관리자 주문 목록 검색 (F-ADM-10): 상태·기간·주문자 조건이 들어온 것만 붙이는 동적 쿼리
@Repository
@RequiredArgsConstructor
public class AdminOrderQueryRepository {

    private final JPAQueryFactory factory;

    // fromAt 이상 ~ toAt 미만 (서비스에서 "종료일 다음 날 0시"로 넘겨서 종료일 하루 전체가 들어간다)
    public Page<OrderEntity> search(OrderStatus status, LocalDateTime fromAt, LocalDateTime toAt, String keyword,
            Long memberId, Pageable pageable) {
        BooleanBuilder where = new BooleanBuilder();
        if (status != null) {
            where.and(orderEntity.orderStatus.eq(status));
        }
        if (fromAt != null) {
            where.and(orderEntity.createdAt.goe(fromAt));
        }
        if (toAt != null) {
            where.and(orderEntity.createdAt.lt(toAt));
        }
        if (keyword != null) {
            where.and(keywordMatches(keyword));
        }
        if (memberId != null) {
            where.and(orderEntity.memberId.eq(memberId));
        }

        // 주문에는 회원 번호만 있어서(연관관계 없음) 회원 번호로 직접 조인한다.
        // leftJoin: 주문자 정보가 없어도 주문은 목록에 나온다
        List<OrderEntity> content = factory.selectFrom(orderEntity)
                .leftJoin(memberEntity).on(memberEntity.memberId.eq(orderEntity.memberId))
                .where(where)
                .orderBy(orderEntity.createdAt.desc(), orderEntity.orderId.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = factory.select(orderEntity.count())
                .from(orderEntity)
                .leftJoin(memberEntity).on(memberEntity.memberId.eq(orderEntity.memberId))
                .where(where)
                .fetchOne();
        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    // 검색어: 주문번호(숫자일 때) 또는 주문자 닉네임·이름·이메일 일부 (대소문자 무시)
    private BooleanBuilder keywordMatches(String keyword) {
        BooleanBuilder builder = new BooleanBuilder();
        if (keyword.chars().allMatch(Character::isDigit) && keyword.length() <= 18) {
            builder.or(orderEntity.orderId.eq(Long.parseLong(keyword)));
        }
        builder.or(memberEntity.nickname.containsIgnoreCase(keyword));
        builder.or(memberEntity.name.containsIgnoreCase(keyword));
        builder.or(memberEntity.email.containsIgnoreCase(keyword));
        return builder;
    }
}
