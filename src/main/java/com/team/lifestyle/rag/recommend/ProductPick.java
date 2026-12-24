package com.team.lifestyle.rag.recommend;

// LLM이 고른 상품 하나. productId: 후보에 적힌 번호, reason: 추천 이유
public record ProductPick(Long productId, String reason) {
}
