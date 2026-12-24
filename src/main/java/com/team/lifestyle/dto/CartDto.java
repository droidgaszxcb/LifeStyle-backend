package com.team.lifestyle.dto;

import java.util.List;

// 장바구니 전체. totalQuantity = 담긴 수량 합 (헤더 배지용, 화면순서도)
public record CartDto(List<CartItemDto> items, int totalQuantity) {
}
