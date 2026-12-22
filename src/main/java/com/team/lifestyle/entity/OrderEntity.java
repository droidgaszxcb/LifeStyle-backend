package com.team.lifestyle.entity;

import java.time.LocalDateTime;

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

@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblOrder")
public class OrderEntity {

    @Id
    @SequenceGenerator(name = "seqOrder", sequenceName = "seqOrder", allocationSize = 1)
    @GeneratedValue(generator = "seqOrder", strategy = GenerationType.SEQUENCE)
    private Long orderId;

    private Long memberId;

    // 같은 결제 요청이 두 번 들어와도 주문이 하나만 생기도록 쓰는 값
    private String requestKey;
    private String requestHash;

    @Enumerated(EnumType.STRING)
    private OrderStatus orderStatus;

    private Long totalAmount;
    private String recipientName;
    private String recipientPhone;
    private String postalCode;
    private String address;
    private String detailAddress;
    private String deliveryRequest;
    private LocalDateTime createdAt;
    private LocalDateTime cancelledAt;

    // 결제하기: 주문 완료(ORDERED) 상태로 만든다. 배송지는 주소록이 아니라 여기에 복사해 둔다
    public static OrderEntity create(Long memberId, String requestKey, String requestHash, Long totalAmount,
            String recipientName, String recipientPhone, String postalCode, String address, String detailAddress,
            String deliveryRequest, LocalDateTime now) {
        OrderEntity order = new OrderEntity();
        order.memberId = memberId;
        order.requestKey = requestKey;
        order.requestHash = requestHash;
        order.orderStatus = OrderStatus.ORDERED;
        order.totalAmount = totalAmount;
        order.recipientName = recipientName;
        order.recipientPhone = recipientPhone;
        order.postalCode = postalCode;
        order.address = address;
        order.detailAddress = detailAddress;
        order.deliveryRequest = deliveryRequest;
        order.createdAt = now;
        return order;
    }
}
