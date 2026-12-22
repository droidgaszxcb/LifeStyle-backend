package com.team.lifestyle.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.enums.MemberStatus;

import jakarta.persistence.LockModeType;

public interface MemberRepository extends JpaRepository<MemberEntity, Long>{

	// 닉네임 중복 확인 (최종 보장은 DB의 UNIQUE(nickname))
	boolean existsByNickname(String nickname);

	// 세션 확인용: 상태만 가볍게 조회 (MemberStatusFilter가 로그인한 요청마다 사용)
	@Query("select m.status from MemberEntity m where m.memberId = :memberId")
	Optional<MemberStatus> findStatusById(@Param("memberId") Long memberId);

	// 회원 행을 잠그고 읽는다 (탈퇴·정지·내 정보 수정·주문·배송지 저장). 같은 회원의 이 작업들은 동시에 와도 차례로 처리된다
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberEntity m where m.memberId = :memberId")
	Optional<MemberEntity> findForUpdate(@Param("memberId") Long memberId);

	// 로그인 성공 시각 기록 (명세 F-MEM-01). 로그인 단계는 트랜잭션 밖이라 회원을 읽지 않고 UPDATE 한 번으로
	@Transactional
	@Modifying
	@Query("update MemberEntity m set m.lastLoginAt = :now where m.memberId = :memberId")
	int updateLastLoginAt(@Param("memberId") Long memberId, @Param("now") LocalDateTime now);

	// 탈퇴: AI 사용 기록은 통계용으로 남기고 회원 번호만 비운다 (명세 F-MYP-05)
	@Modifying
	@Query(value = "UPDATE tblAiUsage SET memberId = NULL WHERE memberId = :memberId", nativeQuery = true)
	int clearAiUsageMember(@Param("memberId") Long memberId);
}
