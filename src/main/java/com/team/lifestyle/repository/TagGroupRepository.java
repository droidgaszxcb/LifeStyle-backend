package com.team.lifestyle.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.TagGroupEntity;

public interface TagGroupRepository extends JpaRepository<TagGroupEntity, Long> {
}
