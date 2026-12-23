package com.team.lifestyle.rag.recommend;

import com.team.lifestyle.dto.ProductListDto;

import java.util.List;
import java.util.Map;

// message: 화면에 보여 줄 안내 문구, products: 상품 카드(없다면 빈 배열)
// reasons: 상품 번호 -> 추천 이유. 이유가 없는 상품은 들어 있지 않다
public record RecommendationResponse(String message, List<ProductListDto> products, Map<Long, String> reasons) {

    //보여 줄 상품이 없을 때
    public static RecommendationResponse empty(String message) {
        return new RecommendationResponse(message, List.of(), Map.of());
    }
}
