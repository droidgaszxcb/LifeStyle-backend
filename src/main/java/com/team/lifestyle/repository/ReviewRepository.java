package com.team.lifestyle.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.ReviewEntity;

import jakarta.persistence.LockModeType;

public interface ReviewRepository extends JpaRepository<ReviewEntity, Long> {

    // 리뷰 수정·삭제: 리뷰 행을 잠그고 읽는다. 버튼을 두 번 눌러 동시에 와도 차례로 처리된다 (두 번째 삭제는 404)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReviewEntity r where r.reviewId = :reviewId")
    Optional<ReviewEntity> findForUpdate(@Param("reviewId") Long reviewId);

    // 주문 상품당 리뷰는 1건
    boolean existsByOrderItemId(Long orderItemId);

    // 주문 상세: 주문 상품들에 이미 쓴 리뷰 (리뷰 쓰기 / 리뷰 수정 버튼 구분)
    List<ReviewEntity> findByOrderItemIdIn(List<Long> orderItemIds);
}
