package com.team.lifestyle.dto;

import com.team.lifestyle.enums.ProductSaleStatus;

// 판매 상태 변경 결과. 판매중으로 열었는데 살 수 있는 옵션이 없으면 saleStatus가 SOLD_OUT으로 온다
public record AdminProductStatusDto(Long productId, ProductSaleStatus saleStatus) {
}
