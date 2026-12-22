package com.team.lifestyle.entity;

import jakarta.persistence.Entity;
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
@Table(name = "tblOrderItem")
public class OrderItemEntity {

    @Id
    @SequenceGenerator(name = "seqOrderItem", sequenceName = "seqOrderItem", allocationSize = 1)
    @GeneratedValue(generator = "seqOrderItem", strategy = GenerationType.SEQUENCE)
    private Long orderItemId;

    private Long orderId;
    private Long productOptionId;

    // 주문 당시의 상품명·옵션명·단가 (나중에 상품이 바뀌어도 주문 기록은 그대로)
    private String productName;
    private String optionName;
    private Long unitPrice;
    private Integer quantity;

    // 주문 당시 값을 복사해서 저장한다 (스냅샷)
    public static OrderItemEntity create(Long orderId, Long productOptionId, String productName, String optionName,
            Long unitPrice, int quantity) {
        OrderItemEntity item = new OrderItemEntity();
        item.orderId = orderId;
        item.productOptionId = productOptionId;
        item.productName = productName;
        item.optionName = optionName;
        item.unitPrice = unitPrice;
        item.quantity = quantity;
        return item;
    }
}
