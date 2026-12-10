package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ProductColorEntity;

public interface ProductColorRepository extends JpaRepository<ProductColorEntity, Long> {

    List<ProductColorEntity> findByProductIdOrderByProductColorIdAsc(Long productId);
}
