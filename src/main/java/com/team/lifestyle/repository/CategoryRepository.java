package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.CategoryEntity;

public interface CategoryRepository extends JpaRepository<CategoryEntity, Long> {

    List<CategoryEntity> findAllByOrderBySortOrderAsc();

    // 하위 카테고리 (상위 카테고리로 상품을 찾을 때 하위까지 포함하려고 사용)
    List<CategoryEntity> findByParentCategoryId(Long parentCategoryId);

    // 종류로 찾기 (예: "전체" 카테고리 = COMMON)
    List<CategoryEntity> findByCategoryType(String categoryType);
}