package com.team.lifestyle.dto;

import java.util.List;

// POST /api/orders/preview 본문
//   path: CART(장바구니에서) / DIRECT(바로 구매)
//   items: [{ optionId, quantity }]  가격은 받지 않는다 (서버가 계산)
public record OrderPreviewRequest(String path, List<OrderLineRequest> items) {
}
