package com.team.lifestyle.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ReviewEntity;

public interface ReviewRepository extends JpaRepository<ReviewEntity, Long> {

    // 주문 상품당 리뷰는 1건
    boolean existsByOrderItemId(Long orderItemId);
}
