package com.team.lifestyle.dto;

import java.math.BigDecimal;
import java.util.List;

// POST /api/admin/products (등록, 명세 F-ADM-03), PUT /api/admin/products/{productId} (수정, F-ADM-05) 본문
// 숫자를 BigDecimal로 받는 이유: 1.5를 1로 조용히 잘라 받지 않고 400으로 알려 주려고 (재고 수정 API와 같은 방식)
//   categoryId: 하위 카테고리(티셔츠·소파 등). 수정할 때는 같은 상품군(의류↔의류) 안에서만 바꿀 수 있다
//   brandId: 선택
//   colors: 색상 이름 목록. 의류는 1개 이상, 가구는 선택. 모든 색상은 옵션 하나 이상이 써야 한다
//   tagIds: 선택. 단, 카테고리에 필수 분류가 있으면 그 분류마다 1개 이상. 수정은 보낸 목록으로 전체 교체
//   options: 등록 때 의류는 없으면 기본 옵션을 만든다. 가구와 수정은 1개 이상
//   measures: 선택. 의류 사이즈별 실측(cm). 수정 때 안 보내면(null) 그대로 두고, []면 모두 지운다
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

    // optionId: 수정 때 이미 있는 옵션이면 그 번호, 새 옵션이면 비운다 (등록 때는 보내지 않는다)
    // color: 위 colors에 있는 이름 (색상이 하나면 생략 가능). sizeId: 의류만. furnitureSpec: 가구만
    //   이미 있는 옵션의 색상·사이즈는 바꿀 수 없다 (장바구니에 담긴 옵션이 다른 옷이 되지 않게)
    // optionName: 없으면 "블랙 / M"처럼 자동으로 만든다 (수정 때 이미 있는 옵션은 지금 이름 그대로)
    // priceAdjustment: 없으면 0
    // stock: 등록·새 옵션은 필수. 이미 있는 옵션은 없으면 그대로
    // expectedStock: 선택. 화면에서 보던 재고. 그사이 주문으로 재고가 바뀌었으면 409 (재고 수정 API와 같다)
    // optionStatus: ON_SALE(판매) / STOPPED(판매 중지). 없으면 지금 상태 그대로. 판매로 열어도 재고가 0이면 SOLD_OUT
    public record OptionItem(Long optionId, String color, Long sizeId, String optionName, BigDecimal priceAdjustment,
            BigDecimal stock, Integer expectedStock, String optionStatus, FurnitureSpec furnitureSpec) {
    }

    public record FurnitureSpec(BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {
    }

    // 상품 상세 응답의 measures와 같은 모양
    public record MeasureGroup(Long sizeId, List<MeasureItem> items) {
    }

    public record MeasureItem(String measureCode, BigDecimal measureValue) {
    }
}
