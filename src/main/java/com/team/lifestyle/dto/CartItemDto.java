package com.team.lifestyle.dto;

import com.team.lifestyle.enums.CartItemStatus;

// 장바구니 한 줄. 단가는 담을 때가 아니라 "지금" 가격 (기본 가격 + 옵션 추가 금액, 명세 F-CRT-02)
// 합계(단가 × 수량)는 화면에서 계산하고, 주문할 때 서버가 다시 확인한다
public record CartItemDto(
        Long cartItemId,
        Long productId,
        String productName,
        String brandName,
        String imageUrl,
        Long optionId,
        String optionName,
        String colorName,
        String sizeName,
        Long basePrice,
        Long priceAdjustment,
        Long unitPrice,
        int quantity,
        int stock,
        CartItemStatus status,
        boolean purchasable) {
}
