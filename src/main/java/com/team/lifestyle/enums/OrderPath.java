package com.team.lifestyle.enums;

// 어디서 주문했는지 (DB에는 저장하지 않음, 명세 F-ORD-01·03)
//   CART   = 장바구니에서 → 결제하면 산 항목을 장바구니에서 지운다
//   DIRECT = 상품 상세에서 바로 구매 → 장바구니는 그대로
public enum OrderPath {
    CART,
    DIRECT
}
