package com.team.lifestyle.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.CategoryEntity;

import jakarta.persistence.LockModeType;

public interface CategoryRepository extends JpaRepository<CategoryEntity, Long> {

    List<CategoryEntity> findAllByOrderBySortOrderAsc();

    // 하위 카테고리 (상위 카테고리로 상품을 찾을 때 하위까지 포함하려고 사용)
    List<CategoryEntity> findByParentCategoryId(Long parentCategoryId);

    // 종류로 찾기 (예: "전체" 카테고리 = COMMON)
    List<CategoryEntity> findByCategoryType(String categoryType);

    // 필수 분류 전체 교체: 같은 카테고리를 동시에 바꾸는 요청을 차례로 처리하려고 카테고리 행을 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CategoryEntity c where c.categoryId = :categoryId")
    Optional<CategoryEntity> findForUpdate(@Param("categoryId") Long categoryId);
}
