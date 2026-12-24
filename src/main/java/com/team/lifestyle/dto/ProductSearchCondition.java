package com.team.lifestyle.dto;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

// 상품 목록 검색 조건 (GET /api/products의 쿼리스트링). 값이 없는 조건은 null이고 무시한다
// 쿼리스트링을 객체로 받으려면 Spring이 setter로 값을 넣으므로 @Setter가 필요하다
@Getter
@Setter
public class ProductSearchCondition {

    private Long categoryId;
    private String keyword;
    // 여러 개 고를 수 있는 조건: 같은 이름을 반복해서 보낸다 (예: color=블랙&color=화이트). 하나만 보내도 된다
    // 같은 조건 안에서는 "또는", 서로 다른 조건끼리는 "그리고"
    private List<Long> brandId;
    private List<String> color;
    private List<Long> sizeId;
    private List<Long> materialId;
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
