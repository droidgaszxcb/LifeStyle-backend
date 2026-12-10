package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.FurnitureSpecEntity;

public interface FurnitureSpecRepository extends JpaRepository<FurnitureSpecEntity, Long> {

    List<FurnitureSpecEntity> findByProductOptionIdIn(List<Long> productOptionIds);
}
