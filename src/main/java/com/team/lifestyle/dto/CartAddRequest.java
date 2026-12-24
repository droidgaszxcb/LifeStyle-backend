package com.team.lifestyle.dto;

// POST /api/cart/items 본문 { "optionId": 51, "quantity": 2 }
public record CartAddRequest(Long optionId, Integer quantity) {
}
