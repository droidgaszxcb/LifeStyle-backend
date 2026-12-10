package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.SizeEntity;

public interface SizeRepository extends JpaRepository<SizeEntity, Long> {

    // 등록 순서 = 화면 순서 (S, M, L, XL, 28, 30 ...)
    List<SizeEntity> findAllByOrderBySizeIdAsc();
}
