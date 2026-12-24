package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.MaterialEntity;

public interface MaterialRepository extends JpaRepository<MaterialEntity, Long> {

    List<MaterialEntity> findAllByOrderByMaterialIdAsc();

    // 특정 최상위 카테고리(의류·가구)와 "전체" 카테고리의 소재
    List<MaterialEntity> findByCategoryIdInOrderByMaterialIdAsc(List<Long> categoryIds);
}
