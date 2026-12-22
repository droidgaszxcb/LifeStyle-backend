package com.team.lifestyle.RAG;

import com.team.lifestyle.dto.ProductListDto;

import java.util.List;

// message: 화면에 보여 줄 안내 문구, products: 상품 카드(없다면 빈 배열)
public record RecommendationResponse(String message, List<ProductListDto> products) {

    //보여 줄 상품이 없을 때
    public static RecommendationResponse empty(String message) {
        return new RecommendationResponse(message, List.of());
    }
}
