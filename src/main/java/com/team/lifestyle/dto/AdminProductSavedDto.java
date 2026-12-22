package com.team.lifestyle.dto;

import java.util.List;

import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;

// POST /api/admin/products (등록), PUT /api/admin/products/{productId} (수정) 응답
// 이어서 이미지를 올릴 때 필요한 번호를 같이 준다 (피팅 이미지 = productColorId, 배치 이미지 = optionId)
// options: 지금 사용 중인 옵션만 (수정에서 빠져 삭제된 옵션은 없다)
public record AdminProductSavedDto(
        Long productId,
        ProductSaleStatus saleStatus,
        List<Color> colors,
        List<Option> options) {

    public record Color(Long productColorId, String colorName) {
    }

    public record Option(Long optionId, String optionName, Integer stock, ProductOptionStatus optionStatus) {
    }
}
