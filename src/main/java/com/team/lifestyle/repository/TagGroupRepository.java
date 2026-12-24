package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.TagGroupEntity;

public interface TagGroupRepository extends JpaRepository<TagGroupEntity, Long> {

    List<TagGroupEntity> findAllByOrderByTagGroupIdAsc();

    List<TagGroupEntity> findByCategoryIdOrderByTagGroupIdAsc(Long categoryId);

    // 같은 이름의 분류가 있는지. 상품군과 상관없이 전체에서 하나 (최종 보장은 DB의 UNIQUE(groupName))
    boolean existsByGroupName(String groupName);
}
