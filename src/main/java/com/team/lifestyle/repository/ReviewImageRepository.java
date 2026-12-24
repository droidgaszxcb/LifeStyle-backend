package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ReviewImageEntity;

public interface ReviewImageRepository extends JpaRepository<ReviewImageEntity, Long> {

    // 여러 리뷰의 사진을 한 번에 (리뷰 목록 한 페이지분)
    List<ReviewImageEntity> findByReviewIdInOrderBySortOrderAsc(List<Long> reviewIds);

    List<ReviewImageEntity> findByReviewIdOrderBySortOrderAsc(Long reviewId);
}
