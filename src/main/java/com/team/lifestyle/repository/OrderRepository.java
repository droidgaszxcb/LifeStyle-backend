package com.team.lifestyle.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.OrderEntity;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {
}
