package com.team.lifestyle.dto;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.ProductSaleStatus;

// 찜 목록의 한 줄: 상품 카드 + 판매 상태(판매 중지·품절 표시용) + 찜한 시각
public record WishlistItemDto(
        ProductListDto product,
        ProductSaleStatus saleStatus,
        LocalDateTime wishedAt) {
}
