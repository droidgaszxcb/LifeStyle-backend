package com.team.lifestyle.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team.lifestyle.entity.MemberStatusHistoryEntity;
import com.team.lifestyle.enums.MemberStatus;

public interface MemberStatusHistoryRepository extends JpaRepository<MemberStatusHistoryEntity, Long> {

    // 한 회원의 상태 변경 기록 (최신순 → 관리자 화면은 가장 최근 변경이 위)
    List<MemberStatusHistoryEntity> findByMemberIdOrderByChangedAtDescMemberStatusHistoryIdDesc(Long memberId);

    // 가장 최근 정지 기록 (상세 화면의 "정지 사유")
    Optional<MemberStatusHistoryEntity> findFirstByMemberIdAndAfterStatusOrderByChangedAtDescMemberStatusHistoryIdDesc(
            Long memberId, MemberStatus afterStatus);
}
