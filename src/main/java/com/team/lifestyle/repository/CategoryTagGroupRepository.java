package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.CategoryTagGroupEntity;

public interface CategoryTagGroupRepository extends JpaRepository<CategoryTagGroupEntity, Long> {

    List<CategoryTagGroupEntity> findByCategoryIdOrderByCategoryTagGroupIdAsc(Long categoryId);

    // 전체 교체: 먼저 지운다. 바로 DELETE를 보내야 이어서 넣는 행과 UNIQUE(categoryId, tagGroupId)가 부딪히지 않는다
    // (saveAll과 섞어 쓰면 Hibernate가 INSERT를 DELETE보다 먼저 보낼 수 있다)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from CategoryTagGroupEntity c where c.categoryId = :categoryId")
    int deleteAllByCategoryId(@Param("categoryId") Long categoryId);
}
