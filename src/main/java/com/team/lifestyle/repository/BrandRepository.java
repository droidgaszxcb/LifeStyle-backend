package com.team.lifestyle.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.BrandEntity;

public interface BrandRepository extends JpaRepository<BrandEntity, Long> {
}
