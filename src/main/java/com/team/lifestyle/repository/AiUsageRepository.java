package com.team.lifestyle.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.AiUsageEntity;

public interface AiUsageRepository extends JpaRepository<AiUsageEntity, Long>{

	@Query(value = """
	        SELECT COALESCE(SUM(a.quotaCount), 0)
	        FROM tblAiUsage a
	        WHERE a.memberId = :memberId
	          AND a.featureType = :featureType
	          AND a.requestedAt >= date_trunc('day', now() AT TIME ZONE 'Asia/Seoul')
	          AND a.requestedAt <  date_trunc('day', now() AT TIME ZONE 'Asia/Seoul')
	                               + interval '1 day'
	        """, nativeQuery = true)
	long getUsedCount(
	        @Param("memberId") Long memberId,
	        @Param("featureType") String featureType
	);
	
	@Query(value = """
	        SELECT COUNT(*)
	        FROM tblAiUsage a
	        WHERE a.memberId = :memberId
	          AND a.entryType = 'REQUEST'
	          AND a.featureType IN ('FITTING', 'FURNITURE_PLACEMENT')
	          AND a.requestStatus IN ('PENDING', 'PROCESSING')
	        """, nativeQuery = true)
	long countInProgress(@Param("memberId") Long memberId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
	        UPDATE tblAiUsage
	        SET requestStatus = 'FAILED',
	            quotaCount = 0,
	            finishedAt = :now,
	            errorCode = 'TIMEOUT',
	            errorMessage = '120초 안에 처리되지 않았습니다.'
	        WHERE memberId = :memberId
	          AND entryType = 'REQUEST'
	          AND featureType IN ('FITTING', 'FURNITURE_PLACEMENT')
	          AND requestStatus IN ('PENDING', 'PROCESSING')
	          AND requestedAt < :threshold
	        """, nativeQuery = true)
	int failTimedOutRequests(@Param("memberId") Long memberId,
	                      @Param("threshold") LocalDateTime threshold,
	                      @Param("now") LocalDateTime now);

	Optional<AiUsageEntity> findByRequestKeyAndEntryType(String requestKey, String string);
}
