package com.team.lifestyle.dto;

import com.team.lifestyle.entity.OrderItemEntity;

// 주문 상품 한 줄. 상품명·옵션명·단가는 "주문 당시" 값 (tblOrderItem에 복사해 둔 것)
// 그래서 나중에 상품 이름이나 가격이 바뀌어도 지난 주문은 그대로 보인다
// productId·imageUrl은 상품 상세로 가는 링크와 사진용 (옵션이 남아 있을 때만, 없으면 null)
public record OrderItemDto(
        Long orderItemId,
        Long productId,
        Long optionId,
        String productName,
        String optionName,
        Long unitPrice,
        int quantity,
        String imageUrl) {

    public static OrderItemDto from(OrderItemEntity item, Long productId, String imageUrl) {
        return new OrderItemDto(
                item.getOrderItemId(),
                productId,
                item.getProductOptionId(),
                item.getProductName(),
                item.getOptionName(),
                item.getUnitPrice(),
                item.getQuantity(),
                imageUrl);
    }
}
