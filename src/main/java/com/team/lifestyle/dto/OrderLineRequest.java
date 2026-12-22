package com.team.lifestyle.dto;

// 주문할 옵션 한 줄 (주문서 작성·결제하기 공통)
public record OrderLineRequest(Long optionId, Integer quantity) {
}
