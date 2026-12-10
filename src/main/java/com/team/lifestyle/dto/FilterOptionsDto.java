package com.team.lifestyle.dto;

import java.util.List;

// 상품 목록 화면의 필터 선택지 (GET /api/filters)
public record FilterOptionsDto(
        List<BrandOption> brands,
        List<SizeOption> sizes,
        List<MaterialOption> materials,
        List<String> colors) {

    public record BrandOption(Long brandId, String brandName) {
    }

    public record SizeOption(Long sizeId, String sizeName) {
    }

    public record MaterialOption(Long materialId, String materialName) {
    }
}
