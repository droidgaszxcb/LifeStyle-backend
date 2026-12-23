package com.team.lifestyle.rag.recommend;

import java.util.List;

// LLM의 답 전체. message: 손님에게 할 말, picks: 고른 상품 (추천 순서대로)
public record SelectionResult(String message, List<ProductPick> picks) {

    // LLM이 picks를 빼먹으면 null이 오므로 빈 목록으로 바꾼다
    public SelectionResult {
        picks = picks == null ? List.of() : picks;
    }
}
