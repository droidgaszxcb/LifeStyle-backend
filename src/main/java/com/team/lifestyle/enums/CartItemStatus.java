package com.team.lifestyle.enums;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;

// 장바구니 항목을 지금 살 수 있는지 (명세 F-CRT-06: 담기·수량 변경·주문 때마다 판매 상태와 재고 확인)
// 위에 있는 것이 우선: 삭제 > 판매 중지 > 품절 > 재고 부족 > 구매 가능
public enum CartItemStatus {
    AVAILABLE("구매할 수 있습니다."),
    NOT_ENOUGH_STOCK("재고가 부족합니다."),
    SOLD_OUT("품절된 상품입니다."),
    STOPPED("판매 중지된 상품입니다."),
    DELETED("삭제된 상품입니다.");

    private final String message;

    CartItemStatus(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }

    // product·option이 null이면(DB에서 사라짐) 삭제로 본다
    public static CartItemStatus of(ProductEntity product, ProductOptionEntity option, int quantity) {
        if (product == null || option == null
                || product.getSaleStatus() == ProductSaleStatus.DELETED || !"Y".equals(option.getEnabled())) {
            return DELETED;
        }
        if (product.getSaleStatus() == ProductSaleStatus.STOPPED
                || option.getOptionStatus() == ProductOptionStatus.STOPPED) {
            return STOPPED;
        }
        int stock = option.getStock() == null ? 0 : option.getStock();
        if (product.getSaleStatus() == ProductSaleStatus.SOLD_OUT
                || option.getOptionStatus() == ProductOptionStatus.SOLD_OUT || stock <= 0) {
            return SOLD_OUT;
        }
        return quantity > stock ? NOT_ENOUGH_STOCK : AVAILABLE;
    }
}
