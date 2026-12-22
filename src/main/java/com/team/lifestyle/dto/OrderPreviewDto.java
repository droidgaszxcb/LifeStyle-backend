package com.team.lifestyle.dto;

import java.util.List;

import com.team.lifestyle.enums.OrderPath;
import com.team.lifestyle.enums.PaymentMethod;

// 주문서 화면 (F-ORD-01). DB에 저장하지 않는다
//   requestId   결제하기(POST /api/orders)에 그대로 보내는 값. 결제 버튼을 두 번 눌러도 주문이 하나만 생기게 하는 표
//   items       장바구니와 같은 모양 (지금 가격·판매 상태). CART면 cartItemId가 있고 DIRECT면 null
//   orderable   모든 상품이 구매 가능(AVAILABLE)할 때만 true → false면 결제 버튼을 막고 문제 상품을 보여 준다
//   금액        살 수 있는 상품만: productAmount = Σ 단가 × 수량, totalQuantity = Σ 수량
//               shippingFee = 0 (명세), totalAmount = productAmount + shippingFee
public record OrderPreviewDto(
        String requestId,
        OrderPath path,
        List<CartItemDto> items,
        int totalQuantity,
        long productAmount,
        long shippingFee,
        long totalAmount,
        boolean orderable,
        List<AddressDto> addresses,
        List<PaymentMethod> paymentMethods) {
}
