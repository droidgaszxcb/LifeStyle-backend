package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.OrderItemEntity;

public interface OrderItemRepository extends JpaRepository<OrderItemEntity, Long> {

    // 여러 주문의 상품을 한 번에 (where orderId in (...)). 주문마다 따로 조회하면 N+1 문제
    List<OrderItemEntity> findByOrderIdInOrderByOrderItemIdAsc(List<Long> orderIds);
}
