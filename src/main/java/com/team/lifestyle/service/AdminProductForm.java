package com.team.lifestyle.service;

import java.math.BigDecimal;
import java.util.List;

import com.team.lifestyle.entity.BrandEntity;
import com.team.lifestyle.enums.ProductOptionStatus;

// 검사를 통과한 상품 입력값 (AdminProductFormChecker가 만든다). 빈 값 채우기·공백 제거까지 끝난 상태라 그대로 저장하면 된다
// groupId: 상품군(의류·가구) 카테고리 번호. 수정 때 상품군이 바뀌는지 확인하는 데 쓴다
// measures: null이면 수정 때 실측을 그대로 둔다
record AdminProductForm(
        Long categoryId,
        Long groupId,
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

    // optionId: 수정 때 이미 있는 옵션. color·sizeId: 없을 수 있음. spec: 의류는 null
    // optionName·stock: 수정 때 이미 있는 옵션은 null이면 지금 값 그대로
    // status: 관리자가 고른 상태 (ON_SALE / STOPPED). null이면 지금 상태 그대로
    record Option(Long optionId, String color, Long sizeId, String optionName, long priceAdjustment,
            Integer stock, Integer expectedStock, ProductOptionStatus status, Spec spec) {
    }

    record Spec(BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {
    }

    record Measure(Long sizeId, String measureCode, BigDecimal measureValue) {
    }
}
