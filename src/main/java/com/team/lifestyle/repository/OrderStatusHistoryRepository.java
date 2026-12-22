package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.OrderStatusHistoryEntity;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistoryEntity, Long> {

    // 한 주문의 상태 변경 기록 (오래된 순 → 화면의 진행 단계 표시)
    List<OrderStatusHistoryEntity> findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(Long orderId);

    // 관리자 주문 상태 이력 (최신순 → 관리자 화면은 가장 최근 변경이 위)
    List<OrderStatusHistoryEntity> findByOrderIdOrderByChangedAtDescOrderStatusHistoryIdDesc(Long orderId);
}
