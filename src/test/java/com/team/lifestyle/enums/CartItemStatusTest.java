package com.team.lifestyle.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.support.TestEntities;

class CartItemStatusTest {

    private ProductEntity product(ProductSaleStatus status) {
        return TestEntities.create(ProductEntity.class, "productId", 1L, "saleStatus", status);
    }

    private ProductOptionEntity option(ProductOptionStatus status, int stock, String enabled) {
        return TestEntities.create(ProductOptionEntity.class,
                "productOptionId", 10L, "productId", 1L, "optionStatus", status, "stock", stock, "enabled", enabled);
    }

    @Test
    @DisplayName("판매 중 + 재고 안이면 구매 가능, 재고보다 많으면 재고 부족")
    void availableAndNotEnoughStock() {
        assertEquals(CartItemStatus.AVAILABLE,
                CartItemStatus.of(product(ProductSaleStatus.ON_SALE), option(ProductOptionStatus.ON_SALE, 5, "Y"), 5));
        assertEquals(CartItemStatus.NOT_ENOUGH_STOCK,
                CartItemStatus.of(product(ProductSaleStatus.ON_SALE), option(ProductOptionStatus.ON_SALE, 5, "Y"), 6));
    }

    @Test
    @DisplayName("재고 0, 옵션 품절, 상품 품절은 모두 품절")
    void soldOut() {
        assertEquals(CartItemStatus.SOLD_OUT,
                CartItemStatus.of(product(ProductSaleStatus.ON_SALE), option(ProductOptionStatus.ON_SALE, 0, "Y"), 1));
        assertEquals(CartItemStatus.SOLD_OUT,
                CartItemStatus.of(product(ProductSaleStatus.ON_SALE), option(ProductOptionStatus.SOLD_OUT, 5, "Y"), 1));
        assertEquals(CartItemStatus.SOLD_OUT,
                CartItemStatus.of(product(ProductSaleStatus.SOLD_OUT), option(ProductOptionStatus.ON_SALE, 5, "Y"), 1));
    }

    @Test
    @DisplayName("우선순위: 삭제 > 판매 중지 > 품절")
    void priority() {
        assertEquals(CartItemStatus.DELETED,
                CartItemStatus.of(product(ProductSaleStatus.DELETED), option(ProductOptionStatus.STOPPED, 0, "Y"), 1));
        assertEquals(CartItemStatus.DELETED,
                CartItemStatus.of(product(ProductSaleStatus.ON_SALE), option(ProductOptionStatus.ON_SALE, 5, "N"), 1));
        assertEquals(CartItemStatus.DELETED, CartItemStatus.of(null, null, 1));
        assertEquals(CartItemStatus.STOPPED,
                CartItemStatus.of(product(ProductSaleStatus.STOPPED), option(ProductOptionStatus.SOLD_OUT, 0, "Y"), 1));
    }
}
