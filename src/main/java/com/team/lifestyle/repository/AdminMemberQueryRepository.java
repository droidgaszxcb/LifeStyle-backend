package com.team.lifestyle.repository;

import static com.team.lifestyle.entity.QMemberEntity.memberEntity;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.enums.MemberStatus;

import lombok.RequiredArgsConstructor;

// 관리자 회원 목록 검색 (F-ADM-08): 상태·검색어 조건이 들어온 것만 붙이는 동적 쿼리
@Repository
@RequiredArgsConstructor
public class AdminMemberQueryRepository {

    private final JPAQueryFactory factory;

    // 최근 가입 순. 같은 시각이면 회원 번호 큰 것 먼저
    public Page<MemberEntity> search(MemberStatus status, String keyword, Pageable pageable) {
        BooleanBuilder where = new BooleanBuilder();
        if (status != null) {
            where.and(memberEntity.status.eq(status));
        }
        if (keyword != null) {
            where.and(keywordMatches(keyword));
        }

        List<MemberEntity> content = factory.selectFrom(memberEntity)
                .where(where)
                .orderBy(memberEntity.createdAt.desc(), memberEntity.memberId.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
        Long total = factory.select(memberEntity.count()).from(memberEntity).where(where).fetchOne();
        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    // 검색어: 회원 번호(숫자일 때) 또는 이메일·이름·닉네임 일부 (대소문자 무시)
    private BooleanBuilder keywordMatches(String keyword) {
        BooleanBuilder builder = new BooleanBuilder();
        if (keyword.chars().allMatch(Character::isDigit) && keyword.length() <= 18) {
            builder.or(memberEntity.memberId.eq(Long.parseLong(keyword)));
        }
        builder.or(memberEntity.email.containsIgnoreCase(keyword));
        builder.or(memberEntity.name.containsIgnoreCase(keyword));
        builder.or(memberEntity.nickname.containsIgnoreCase(keyword));
        return builder;
    }
}
