package com.team.lifestyle.dto;

import com.team.lifestyle.enums.ProductOptionStatus;

// GET /api/admin/products/{productId}/options 한 줄 (재고 관리 화면용, 판매중지·품절 옵션도 모두)
//   price = 기본가 + 추가 금액
public record AdminProductOptionDto(
        Long optionId,
        String optionName,
        Long productColorId,
        String colorName,
        Long sizeId,
        String sizeName,
        Long priceAdjustment,
        Long price,
        Integer stock,
        ProductOptionStatus optionStatus) {
}
