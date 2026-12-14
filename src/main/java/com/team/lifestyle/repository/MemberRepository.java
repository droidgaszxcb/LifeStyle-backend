package com.team.lifestyle.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.MemberEntity;

import jakarta.persistence.LockModeType;

public interface MemberRepository extends JpaRepository<MemberEntity, Long>{

	
	@Lock(LockModeType.PESSIMISTIC_WRITE)	// 쓰기 잠금. 트랜잭션 처리 끝날 때 풀림
	@Query("SELECT m FROM MemberEntity m WHERE m.memberId = :memberId")
	Optional<MemberEntity> findByIdForUpdate(@Param("memberId") Long memberId);
	
}
