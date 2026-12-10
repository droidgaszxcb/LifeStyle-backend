package com.team.lifestyle.dto;

import java.util.List;

// 메인 페이지 (GET /api/main): 카테고리 바로가기, 신상품, 인기 상품
public record MainDto(
        List<CategoryDto> categories,
        List<ProductListDto> newProducts,
        List<ProductListDto> popularProducts) {
}
