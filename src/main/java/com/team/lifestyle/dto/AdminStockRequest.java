package com.team.lifestyle.dto;

import java.math.BigDecimal;

// PATCH /api/admin/options/{optionId}/stock 본문
//   stock: 새 재고 (0 이상 정수). 1.5 같은 값을 1로 잘라 받지 않도록 BigDecimal로 받아서 직접 확인한다
//   expectedStock: 선택. 관리자가 화면에서 보고 있던 재고. 보내면 그사이 주문으로 재고가 바뀌었을 때 409로 막는다
public record AdminStockRequest(BigDecimal stock, Integer expectedStock) {
}
