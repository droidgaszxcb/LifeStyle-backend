package com.team.lifestyle.dto;

import java.util.List;

import com.team.lifestyle.enums.ProductSaleStatus;

// POST /api/admin/products 응답
// 이어서 이미지를 올릴 때 필요한 번호를 같이 준다 (피팅 이미지 = productColorId, 배치 이미지 = optionId)
public record AdminProductCreatedDto(
        Long productId,
        ProductSaleStatus saleStatus,
        List<Color> colors,
        List<Option> options) {

    public record Color(Long productColorId, String colorName) {
    }

    public record Option(Long optionId, String optionName) {
    }
}
