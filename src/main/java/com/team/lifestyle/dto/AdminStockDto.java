package com.team.lifestyle.dto;

import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;

// 재고 수정 결과: 바뀐 옵션 재고·상태와, 그 결과 상품 판매 상태 (품절 ↔ 판매중이 자동으로 바뀔 수 있다)
public record AdminStockDto(
        Long optionId,
        Long productId,
        Integer stock,
        ProductOptionStatus optionStatus,
        ProductSaleStatus productSaleStatus) {
}
