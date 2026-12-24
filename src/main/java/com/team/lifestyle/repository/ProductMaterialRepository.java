package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ProductMaterialEntity;

public interface ProductMaterialRepository extends JpaRepository<ProductMaterialEntity, Long> {

    List<ProductMaterialEntity> findByProductId(Long productId);
}
