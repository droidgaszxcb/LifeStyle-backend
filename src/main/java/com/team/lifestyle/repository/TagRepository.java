package com.team.lifestyle.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.TagEntity;

import jakarta.persistence.LockModeType;

public interface TagRepository extends JpaRepository<TagEntity, Long> {

    // 태그 수정: 태그 행을 잠그고 읽는다. 관리자 두 명이 이름과 사용 여부를 동시에 바꿔도 차례로 처리된다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TagEntity t where t.tagId = :tagId")
    Optional<TagEntity> findForUpdate(@Param("tagId") Long tagId);

    // 같은 분류에 같은 이름이 있는지 (최종 보장은 DB의 UNIQUE(tagGroupId, tagName))
    boolean existsByTagGroupIdAndTagName(Long tagGroupId, String tagName);

    // 관리자 태그 목록·필수 분류 조회: 여러 분류의 태그를 한 번에 (태그 번호 순)
    List<TagEntity> findByTagGroupIdInOrderByTagIdAsc(Collection<Long> tagGroupIds);
}
