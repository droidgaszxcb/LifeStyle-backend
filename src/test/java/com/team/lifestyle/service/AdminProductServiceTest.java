package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.team.lifestyle.dto.AdminProductOptionDto;
import com.team.lifestyle.dto.AdminProductStatusRequest;
import com.team.lifestyle.dto.AdminProductSummaryDto;
import com.team.lifestyle.dto.AdminStockDto;
import com.team.lifestyle.dto.AdminStockRequest;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.SizeRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class AdminProductServiceTest {

    @Mock private ProductQueryRepository productQueryRepository;
    @Mock private ProductRepository productRepository;
    @Mock private ProductOptionRepository productOptionRepository;
    @Mock private ProductColorRepository productColorRepository;
    @Mock private SizeRepository sizeRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private ProductService productService;
    @Mock private VectorSyncMarker vectorSyncMarker;

    @InjectMocks
    private AdminProductService adminProductService;

    private ProductOptionEntity option(int stock, ProductOptionStatus status, String enabled) {
        return TestEntities.create(ProductOptionEntity.class, "productOptionId", 100L, "productId", 7L,
                "stock", stock, "optionStatus", status, "enabled", enabled);
    }

    private ProductEntity product(ProductSaleStatus status) {
        return TestEntities.create(ProductEntity.class, "productId", 7L, "categoryId", 4L, "productName", "티셔츠",
                "basePrice", 30000L, "saleStatus", status);
    }

    private void productAfter(ProductSaleStatus status) {
        when(productRepository.findById(7L)).thenReturn(Optional.of(product(status)));
    }

    @Test
    @DisplayName("옵션별 재고: 가구처럼 사이즈·색상이 없는 옵션도 조회된다 (이름만 null)")
    void getOptionsWithoutSize() {
        productAfter(ProductSaleStatus.ON_SALE);
        when(productOptionRepository.findByProductIdAndEnabledOrderByProductOptionIdAsc(7L, "Y"))
                .thenReturn(List.of(option(3, ProductOptionStatus.ON_SALE, "Y")));

        AdminProductOptionDto result = adminProductService.getOptions(7L).get(0);
        assertNull(result.sizeName());
        assertNull(result.colorName());
        assertEquals(30000L, result.price());
    }

    // ── 목록 ──

    @Test
    @DisplayName("목록: 판매 상태가 없으면 삭제·판매중지까지 4가지 모두로 찾고, 상품군·재고 합계를 붙인다 (옵션 없는 상품은 0)")
    void getProducts() {
        when(productService.findCategoryIds(null)).thenReturn(null);
        when(productQueryRepository.search(any(), eq(null), eq(Arrays.asList(ProductSaleStatus.values())), any()))
                .thenReturn(new PageImpl<>(List.of(product(ProductSaleStatus.STOPPED)), PageRequest.of(0, 20), 1));
        when(productService.findMainImageUrls(List.of(7L))).thenReturn(Map.of(7L, "/images/7.jpg"));
        when(productOptionRepository.summarizeStock(List.of(7L), ProductOptionStatus.SOLD_OUT)).thenReturn(List.of());
        when(categoryRepository.findAll()).thenReturn(List.of(
                TestEntities.create(CategoryEntity.class, "categoryId", 1L, "categoryName", "의류"),
                TestEntities.create(CategoryEntity.class, "categoryId", 4L, "parentCategoryId", 1L, "categoryName", "티셔츠")));

        PageResponseDto<AdminProductSummaryDto> result = adminProductService.getProducts(null, null, "  ", 1, 20);

        AdminProductSummaryDto row = result.getItems().get(0);
        assertEquals("티셔츠", row.categoryName());
        assertEquals("의류", row.productGroup());
        assertEquals(ProductSaleStatus.STOPPED, row.saleStatus());
        assertEquals(0, row.totalStock());
        assertEquals("/images/7.jpg", row.mainImageUrl());
    }

    @Test
    @DisplayName("목록: 없는 판매 상태는 400")
    void getProductsBadStatus() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> adminProductService.getProducts("SELLING", null, null, 1, 20));
        assertEquals("saleStatus", e.getErrors().get(0).field());
        verifyNoInteractions(productQueryRepository);
    }

    // ── 재고 수정 ──

    @Test
    @DisplayName("재고 0: 옵션 품절 → 살 수 있는 옵션이 남았는지 보고 상품 품절 처리를 시도한다")
    void stockToZero() {
        ProductOptionEntity option = option(3, ProductOptionStatus.ON_SALE, "Y");
        when(productOptionRepository.findForUpdate(100L)).thenReturn(Optional.of(option));
        productAfter(ProductSaleStatus.SOLD_OUT);

        AdminStockDto result = adminProductService.changeStock(100L, new AdminStockRequest(BigDecimal.ZERO, 3));

        assertEquals(ProductOptionStatus.SOLD_OUT, result.optionStatus());
        assertEquals(ProductSaleStatus.SOLD_OUT, result.productSaleStatus());
        verify(productRepository).closeSoldOut(eq(List.of(7L)), eq(ProductSaleStatus.ON_SALE), eq(ProductSaleStatus.SOLD_OUT),
                eq(ProductOptionStatus.ON_SALE), any());
        verify(productRepository, never()).reopenSoldOut(anyList(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("재입고: 품절 옵션을 채우면 판매중 → 품절 상품도 판매중으로")
    void restock() {
        ProductOptionEntity option = option(0, ProductOptionStatus.SOLD_OUT, "Y");
        when(productOptionRepository.findForUpdate(100L)).thenReturn(Optional.of(option));
        productAfter(ProductSaleStatus.ON_SALE);

        AdminStockDto result = adminProductService.changeStock(100L, new AdminStockRequest(new BigDecimal("10"), null));

        assertEquals(10, result.stock());
        assertEquals(ProductOptionStatus.ON_SALE, result.optionStatus());
        verify(productRepository).reopenSoldOut(eq(List.of(7L)), eq(ProductSaleStatus.SOLD_OUT), eq(ProductSaleStatus.ON_SALE),
                eq(ProductOptionStatus.ON_SALE), any());
    }

    @Test
    @DisplayName("판매중지 옵션은 재고를 채워도 판매중지 그대로, 상품 상태도 건드리지 않는다. 5→8처럼 계속 살 수 있으면 상품도 그대로")
    void stoppedAndNoChange() {
        when(productOptionRepository.findForUpdate(100L)).thenReturn(Optional.of(option(0, ProductOptionStatus.STOPPED, "Y")));
        productAfter(ProductSaleStatus.ON_SALE);
        assertEquals(ProductOptionStatus.STOPPED,
                adminProductService.changeStock(100L, new AdminStockRequest(new BigDecimal("5"), null)).optionStatus());

        when(productOptionRepository.findForUpdate(100L)).thenReturn(Optional.of(option(5, ProductOptionStatus.ON_SALE, "Y")));
        assertEquals(8, adminProductService.changeStock(100L, new AdminStockRequest(new BigDecimal("8.0"), 5)).stock());

        verify(productRepository, never()).reopenSoldOut(anyList(), any(), any(), any(), any());
        verify(productRepository, never()).closeSoldOut(anyList(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("화면에서 본 재고(expectedStock)와 지금 재고가 다르면 409, 아무것도 바꾸지 않는다")
    void stockChangedMeanwhile() {
        ProductOptionEntity option = option(4, ProductOptionStatus.ON_SALE, "Y");
        when(productOptionRepository.findForUpdate(100L)).thenReturn(Optional.of(option));

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminProductService.changeStock(100L, new AdminStockRequest(BigDecimal.TEN, 5)));

        assertEquals(ErrorCode.STOCK_CHANGED, e.getErrorCode());
        assertEquals(4, option.getStock());
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("빈 값·음수·소수·100만 초과는 DB 조회 없이 400, 삭제된 옵션은 404")
    void invalid() {
        for (BigDecimal bad : Arrays.asList(null, new BigDecimal("-1"), new BigDecimal("1.5"), new BigDecimal("1000001"))) {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> adminProductService.changeStock(100L, new AdminStockRequest(bad, null)));
            assertEquals("stock", e.getErrors().get(0).field());
        }
        assertThrows(BusinessException.class, () -> adminProductService.changeStock(100L, null));
        verifyNoInteractions(productOptionRepository);

        when(productOptionRepository.findForUpdate(100L)).thenReturn(Optional.of(option(1, ProductOptionStatus.STOPPED, "N")));
        assertEquals(ErrorCode.OPTION_NOT_FOUND, assertThrows(BusinessException.class,
                () -> adminProductService.changeStock(100L, new AdminStockRequest(BigDecimal.ONE, null))).getErrorCode());
    }

    // ── 판매 상태 변경·삭제 ──

    private ProductEntity locked(ProductSaleStatus status) {
        ProductEntity product = product(status);
        when(productRepository.findForUpdate(7L)).thenReturn(Optional.of(product));
        return product;
    }

    private ProductSaleStatus change(String status) {
        return adminProductService.changeStatus(7L, new AdminProductStatusRequest(status)).saleStatus();
    }

    @Test
    @DisplayName("판매중지: 상태와 수정 시각이 바뀌고 벡터 삭제로 표시한다")
    void stop() {
        ProductEntity product = locked(ProductSaleStatus.ON_SALE);

        assertEquals(ProductSaleStatus.STOPPED, change("stopped"));

        assertEquals(ProductSaleStatus.STOPPED, product.getSaleStatus());
        assertNotNull(product.getUpdatedAt());
        verify(vectorSyncMarker).markRemoved(eq(7L), any());
    }

    @Test
    @DisplayName("판매 재개: 살 수 있는 옵션이 있으면 판매중, 벡터를 다시 만들도록 표시. 잠금은 옵션 → 상품 순서")
    void reopen() {
        when(productOptionRepository.findAllForUpdate(7L)).thenReturn(List.of(
                option(0, ProductOptionStatus.SOLD_OUT, "Y"), option(2, ProductOptionStatus.ON_SALE, "Y")));
        locked(ProductSaleStatus.STOPPED);

        assertEquals(ProductSaleStatus.ON_SALE, change("ON_SALE"));

        verify(vectorSyncMarker).markRestored(eq(7L), any());
        InOrder order = inOrder(productOptionRepository, productRepository);
        order.verify(productOptionRepository).findAllForUpdate(7L);
        order.verify(productRepository).findForUpdate(7L);
    }

    @Test
    @DisplayName("판매 재개: 재고가 없거나 판매중지 옵션뿐이면 품절이 된다 (벡터는 다시 만든다)")
    void reopenWithoutStock() {
        when(productOptionRepository.findAllForUpdate(7L)).thenReturn(List.of(
                option(0, ProductOptionStatus.SOLD_OUT, "Y"), option(5, ProductOptionStatus.STOPPED, "Y")));
        ProductEntity product = locked(ProductSaleStatus.STOPPED);

        assertEquals(ProductSaleStatus.SOLD_OUT, change("ON_SALE"));

        assertEquals(ProductSaleStatus.SOLD_OUT, product.getSaleStatus());
        verify(vectorSyncMarker).markRestored(eq(7L), any());
    }

    @Test
    @DisplayName("판매중 ↔ 품절은 벡터를 건드리지 않는다")
    void soldOutKeepsVector() {
        locked(ProductSaleStatus.ON_SALE);
        assertEquals(ProductSaleStatus.SOLD_OUT, change("SOLD_OUT"));
        when(productOptionRepository.findAllForUpdate(7L)).thenReturn(List.of(option(2, ProductOptionStatus.ON_SALE, "Y")));
        locked(ProductSaleStatus.SOLD_OUT);
        assertEquals(ProductSaleStatus.ON_SALE, change("ON_SALE"));
        verifyNoInteractions(vectorSyncMarker);
    }

    @Test
    @DisplayName("이미 그 상태면 아무것도 바꾸지 않는다 (수정 시각도 그대로)")
    void sameStatus() {
        ProductEntity product = locked(ProductSaleStatus.STOPPED);
        assertEquals(ProductSaleStatus.STOPPED, change("STOPPED"));
        assertNull(product.getUpdatedAt());
        verifyNoInteractions(vectorSyncMarker);
    }

    @Test
    @DisplayName("DELETED·없는 값·빈 값은 DB 조회 없이 400")
    void invalidTarget() {
        for (String bad : Arrays.asList("DELETED", "SELLING", " ", null)) {
            BusinessException e = assertThrows(BusinessException.class, () -> change(bad));
            assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
            assertEquals("saleStatus", e.getErrors().get(0).field());
        }
        assertThrows(BusinessException.class, () -> adminProductService.changeStatus(7L, null));
        verifyNoInteractions(productRepository, productOptionRepository);
    }

    @Test
    @DisplayName("삭제: 행은 남기고 DELETED로, 벡터 삭제로 표시")
    void deleteProduct() {
        ProductEntity product = locked(ProductSaleStatus.SOLD_OUT);
        adminProductService.delete(7L);
        assertEquals(ProductSaleStatus.DELETED, product.getSaleStatus());
        verify(vectorSyncMarker).markRemoved(eq(7L), any());
        verify(productRepository, never()).delete(any());
    }

    @Test
    @DisplayName("이미 삭제된 상품은 다시 삭제도, 상태 변경도 404")
    void deletedProduct() {
        locked(ProductSaleStatus.DELETED);
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND,
                assertThrows(BusinessException.class, () -> adminProductService.delete(7L)).getErrorCode());
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND,
                assertThrows(BusinessException.class, () -> change("STOPPED")).getErrorCode());
        verifyNoInteractions(vectorSyncMarker);
    }
}
