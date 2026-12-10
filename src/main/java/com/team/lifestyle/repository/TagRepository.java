package com.team.lifestyle.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.TagEntity;

public interface TagRepository extends JpaRepository<TagEntity, Long> {
}
