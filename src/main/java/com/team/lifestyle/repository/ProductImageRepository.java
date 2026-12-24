package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ProductImageEntity;
import com.team.lifestyle.enums.ProductImageType;

public interface ProductImageRepository extends JpaRepository<ProductImageEntity, Long> {

    // 여러 상품의 특정 종류 이미지를 한 번에 조회 (목록 화면의 대표 이미지용)
    List<ProductImageEntity> findByProductIdInAndImageTypeOrderBySortOrderAsc(
            List<Long> productIds, ProductImageType imageType);

    // 상품 하나의 모든 이미지 (상품 상세용)
    List<ProductImageEntity> findByProductIdOrderBySortOrderAscProductImageIdAsc(Long productId);

    // 같은 파일을 쓰는 다른 이미지가 있는지 (기존 상품은 대표 사진과 피팅 사진이 파일 하나를 같이 쓴다)
    boolean existsByImagePathAndProductImageIdNot(String imagePath, Long productImageId);
}
