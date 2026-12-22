package com.team.lifestyle.entity;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderStatus;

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

// 주문 상태가 바뀔 때마다 한 줄씩 쌓이는 기록 (누가, 언제, 무엇에서 무엇으로)
// 첫 줄은 주문 생성: beforeStatus = null → afterStatus = ORDERED
@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblOrderStatusHistory")
public class OrderStatusHistoryEntity {

    @Id
    @SequenceGenerator(name = "seqOrderStatusHistory", sequenceName = "seqOrderStatusHistory", allocationSize = 1)
    @GeneratedValue(generator = "seqOrderStatusHistory", strategy = GenerationType.SEQUENCE)
    private Long orderStatusHistoryId;

    private Long orderId;

    // 바꾼 사람 (회원 번호). 탈퇴 등으로 비어 있을 수 있다
    private Long actorId;

    @Enumerated(EnumType.STRING)
    private MemberRole actorRole;

    @Enumerated(EnumType.STRING)
    private OrderStatus beforeStatus;

    @Enumerated(EnumType.STRING)
    private OrderStatus afterStatus;

    // 취소일 때만: 사유 코드(CHANGE_OF_MIND 등, 목록은 화면 상수)와 직접 입력한 내용
    private String cancelReason;

    private String reasonDetail;

    private LocalDateTime changedAt;

    // 상태가 바뀔 때 한 줄 남긴다. 취소가 아니면 cancelReason, reasonDetail은 null
    public static OrderStatusHistoryEntity of(Long orderId, Long actorId, MemberRole actorRole,
            OrderStatus beforeStatus, OrderStatus afterStatus, String cancelReason, String reasonDetail,
            LocalDateTime changedAt) {
        OrderStatusHistoryEntity history = new OrderStatusHistoryEntity();
        history.orderId = orderId;
        history.actorId = actorId;
        history.actorRole = actorRole;
        history.beforeStatus = beforeStatus;
        history.afterStatus = afterStatus;
        history.cancelReason = cancelReason;
        history.reasonDetail = reasonDetail;
        history.changedAt = changedAt;
        return history;
    }
}
