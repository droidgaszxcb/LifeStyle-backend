package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ProductOptionEntity;

public interface ProductOptionRepository extends JpaRepository<ProductOptionEntity, Long> {

    // enabled = 'Y'인 옵션만 (삭제된 옵션 제외)
    List<ProductOptionEntity> findByProductIdAndEnabledOrderByProductOptionIdAsc(Long productId, String enabled);
}
