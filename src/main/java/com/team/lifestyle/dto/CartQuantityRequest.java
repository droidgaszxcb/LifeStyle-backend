package com.team.lifestyle.dto;

// PATCH /api/cart/items/{cartItemId} 본문 { "quantity": 3 }
public record CartQuantityRequest(Integer quantity) {
}
