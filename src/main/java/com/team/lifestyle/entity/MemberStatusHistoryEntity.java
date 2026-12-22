package com.team.lifestyle.entity;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.MemberStatus;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 관리자가 회원 상태(활성 ↔ 정지)를 바꿀 때마다 한 줄씩 쌓이는 기록 (F-ADM-09)
@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblMemberStatusHistory")
public class MemberStatusHistoryEntity {

    @Id
    @SequenceGenerator(name = "seqMemberStatusHistory", sequenceName = "seqMemberStatusHistory", allocationSize = 1)
    @GeneratedValue(generator = "seqMemberStatusHistory", strategy = GenerationType.SEQUENCE)
    private Long memberStatusHistoryId;

    private Long memberId;

    // 처리한 관리자 회원 번호 (세션에서)
    private Long adminId;

    @Enumerated(EnumType.STRING)
    private MemberStatus beforeStatus;

    @Enumerated(EnumType.STRING)
    private MemberStatus afterStatus;

    // 정지 사유 (정지는 필수, 해제는 선택)
    private String reason;

    private LocalDateTime changedAt;

    public static MemberStatusHistoryEntity of(Long memberId, Long adminId, MemberStatus beforeStatus,
            MemberStatus afterStatus, String reason, LocalDateTime changedAt) {
        MemberStatusHistoryEntity history = new MemberStatusHistoryEntity();
        history.memberId = memberId;
        history.adminId = adminId;
        history.beforeStatus = beforeStatus;
        history.afterStatus = afterStatus;
        history.reason = reason;
        history.changedAt = changedAt;
        return history;
    }
}
