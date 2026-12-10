package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ProductTagEntity;

public interface ProductTagRepository extends JpaRepository<ProductTagEntity, Long> {

    List<ProductTagEntity> findByProductId(Long productId);
}
