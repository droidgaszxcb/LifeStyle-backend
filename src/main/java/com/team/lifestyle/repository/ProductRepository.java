package com.team.lifestyle.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.ProductEntity;

// 상품 목록 검색(필터)은 ProductQueryRepository(QueryDSL)에서 한다
public interface ProductRepository extends JpaRepository<ProductEntity, Long> {
}
