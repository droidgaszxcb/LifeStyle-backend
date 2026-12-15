package com.team.lifestyle.dto;

import java.math.BigDecimal;
import java.util.List;

// POST /api/admin/products 본문 (명세 F-ADM-03)
// 숫자를 BigDecimal로 받는 이유: 1.5를 1로 조용히 잘라 받지 않고 400으로 알려 주려고 (재고 수정 API와 같은 방식)
//   categoryId: 하위 카테고리(티셔츠·소파 등). brandId: 선택
//   colors: 색상 이름 목록. 의류는 1개 이상, 가구는 선택
//   tagIds: 선택. 단, 카테고리에 필수 분류가 있으면 그 분류마다 1개 이상
//   options: 의류는 없으면 기본 옵션을 만든다. 가구는 치수가 필요해서 1개 이상
//   measures: 선택. 의류 사이즈별 실측(cm)
public record AdminProductRequest(
        Long categoryId,
        Long brandId,
        String productName,
        String description,
        BigDecimal basePrice,
        List<String> colors,
        List<MaterialItem> materials,
        List<Long> tagIds,
        List<OptionItem> options,
        List<MeasureGroup> measures) {

    // ratio: 혼용률(%). 의류는 필수이고 합계 100, 가구는 보내지 않는다
    public record MaterialItem(Long materialId, BigDecimal ratio) {
    }

    // color: 위 colors에 있는 이름 (색상이 하나면 생략 가능). sizeId: 의류만. furnitureSpec: 가구만
    // optionName: 없으면 "블랙 / M"처럼 자동으로 만든다. priceAdjustment: 없으면 0
    public record OptionItem(String color, Long sizeId, String optionName, BigDecimal priceAdjustment,
            BigDecimal stock, FurnitureSpec furnitureSpec) {
    }

    public record FurnitureSpec(BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {
    }

    // 상품 상세 응답의 measures와 같은 모양
    public record MeasureGroup(Long sizeId, List<MeasureItem> items) {
    }

    public record MeasureItem(String measureCode, BigDecimal measureValue) {
    }
}
