package com.team.lifestyle.dto;

// PATCH /api/admin/products/{productId}/status 본문
//   saleStatus: ON_SALE(판매중) / SOLD_OUT(품절) / STOPPED(판매중지). 삭제(DELETED)는 상품 삭제 API로만
public record AdminProductStatusRequest(String saleStatus) {
}
