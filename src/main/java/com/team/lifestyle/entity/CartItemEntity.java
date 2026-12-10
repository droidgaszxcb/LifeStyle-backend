package com.team.lifestyle.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 장바구니 항목. 회원 + 옵션은 하나만 (UNIQUE(memberId, productOptionId)) → 같은 옵션을 또 담으면 수량을 합친다
@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblCartItem")
public class CartItemEntity {

    @Id
    @SequenceGenerator(name = "seqCartItem", sequenceName = "seqCartItem", allocationSize = 1)
    @GeneratedValue(generator = "seqCartItem", strategy = GenerationType.SEQUENCE)
    private Long cartItemId;

    private Long memberId;

    private Long productOptionId;

    private Integer quantity;

    private LocalDateTime createdAt;

    public void changeQuantity(int quantity) {
        this.quantity = quantity;
    }
}
