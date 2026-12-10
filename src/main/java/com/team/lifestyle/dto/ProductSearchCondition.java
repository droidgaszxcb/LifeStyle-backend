package com.team.lifestyle.dto;

import lombok.Getter;
import lombok.Setter;

// 상품 목록 검색 조건 (GET /api/products의 쿼리스트링). 값이 없는 조건은 null이고 무시한다
// 쿼리스트링을 객체로 받으려면 Spring이 setter로 값을 넣으므로 @Setter가 필요하다
@Getter
@Setter
public class ProductSearchCondition {

    private Long categoryId;
    private String keyword;
    private Long brandId;
    private String color;
    private Long sizeId;
    private Long materialId;
    private Long minPrice;
    private Long maxPrice;

    // 가구 치수 (mm)
    private Integer minWidth;
    private Integer maxWidth;
    private Integer minDepth;
    private Integer maxDepth;
    private Integer minHeight;
    private Integer maxHeight;

    private int page = 1;
    private int size = 20;
    private String sort = "latest";

    // 가구 치수 조건이 하나라도 있는지
    public boolean hasFurnitureSize() {
        return minWidth != null || maxWidth != null
                || minDepth != null || maxDepth != null
                || minHeight != null || maxHeight != null;
    }
}
