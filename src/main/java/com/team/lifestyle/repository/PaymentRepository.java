package com.team.lifestyle.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.PaymentEntity;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {

    Optional<PaymentEntity> findByOrderId(Long orderId);
}
