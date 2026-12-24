package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.MeasureEntity;

public interface MeasureRepository extends JpaRepository<MeasureEntity, Long> {

    List<MeasureEntity> findByProductIdOrderBySizeIdAscMeasureIdAsc(Long productId);
}
