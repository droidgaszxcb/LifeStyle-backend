package com.team.lifestyle.service;

import java.math.BigDecimal;
import java.util.List;

import com.team.lifestyle.entity.BrandEntity;

// 검사를 통과한 상품 입력값 (AdminProductFormChecker가 만든다). 빈 값 채우기·공백 제거까지 끝난 상태라 그대로 저장하면 된다
record AdminProductForm(
        Long categoryId,
        BrandEntity brand,
        String productName,
        String description,
        long basePrice,
        List<String> colors,
        List<Material> materials,
        List<Long> tagIds,
        List<Option> options,
        List<Measure> measures) {

    // ratio: 가구는 null
    record Material(Long materialId, BigDecimal ratio) {
    }

    // color·sizeId: 없을 수 있음. spec: 의류는 null
    record Option(String color, Long sizeId, String optionName, long priceAdjustment, int stock, Spec spec) {
    }

    record Spec(BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {
    }

    record Measure(Long sizeId, String measureCode, BigDecimal measureValue) {
    }
}
