package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team.lifestyle.dto.CartAddRequest;
import com.team.lifestyle.dto.CartDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.dto.CartQuantityRequest;
import com.team.lifestyle.entity.CartItemEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.enums.CartItemStatus;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.SizeRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final Long ME = 2L;
    private static final Long OTHER = 3L;
    private static final Long PRODUCT = 7L;
    private static final Long OPTION = 51L;

    @Mock private CartItemRepository cartItemRepository;
    @Mock private ProductOptionRepository productOptionRepository;
    @Mock private ProductRepository productRepository;
    @Mock private ProductQueryRepository productQueryRepository;
    @Mock private ProductColorRepository productColorRepository;
    @Mock private SizeRepository sizeRepository;
    @Mock private ProductService productService;

    @InjectMocks
    private CartService cartService;

    private ProductEntity product(ProductSaleStatus status) {
        return TestEntities.create(ProductEntity.class,
                "productId", PRODUCT, "productName", "셔츠", "basePrice", 30000L, "saleStatus", status);
    }

    private ProductOptionEntity option(ProductOptionStatus status, int stock) {
        return TestEntities.create(ProductOptionEntity.class, "productOptionId", OPTION, "productId", PRODUCT,
                "optionName", "네이비 / L", "priceAdjustment", 2000L, "stock", stock, "optionStatus", status, "enabled", "Y");
    }

    private CartItemEntity item(Long cartItemId, Long memberId, int quantity) {
        return TestEntities.create(CartItemEntity.class, "cartItemId", cartItemId, "memberId", memberId,
                "productOptionId", OPTION, "quantity", quantity, "createdAt", LocalDateTime.of(2026, 12, 10, 12, 0));
    }

    // 담기 성공 뒤 응답 한 줄을 만들 때 쓰는 조회들
    private void stubLine(ProductEntity product, ProductOptionEntity option) {
        when(productOptionRepository.findAllById(List.of(OPTION))).thenReturn(List.of(option));
        when(productQueryRepository.findAllWithBrand(List.of(PRODUCT))).thenReturn(List.of(product));
        when(productService.findMainImageUrls(List.of(PRODUCT))).thenReturn(Map.of(PRODUCT, "/images/p.jpg"));
    }

    @Test
    @DisplayName("수량이 0이거나 옵션이 없으면 필드 오류를 모두 모아 400")
    void addValidatesInput() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.add(ME, new CartAddRequest(null, 0)));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of("optionId", "quantity"), e.getErrors().stream().map(f -> f.field()).toList());
        verifyNoInteractions(cartItemRepository);
    }

    @Test
    @DisplayName("없는 옵션은 404")
    void addMissingOption() {
        when(productOptionRepository.findById(999L)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.add(ME, new CartAddRequest(999L, 1)));

        assertEquals(ErrorCode.OPTION_NOT_FOUND, e.getErrorCode());
    }

    @Test
    @DisplayName("품절 옵션은 409 NOT_PURCHASABLE이고, 담지 않는다")
    void addSoldOut() {
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option(ProductOptionStatus.SOLD_OUT, 0)));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product(ProductSaleStatus.ON_SALE)));
        when(cartItemRepository.findByMemberIdAndProductOptionId(ME, OPTION)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.add(ME, new CartAddRequest(OPTION, 1)));

        assertEquals(ErrorCode.NOT_PURCHASABLE, e.getErrorCode());
        assertEquals("품절된 상품입니다.", e.getErrors().get(0).message());
        verify(cartItemRepository, never()).addOrMerge(any(), any(), anyInt(), anyInt(), any());
    }

    @Test
    @DisplayName("이미 담긴 수량과 합쳐서 재고를 넘으면 409 OUT_OF_STOCK (이미 담긴 수량 안내)")
    void addOverStockWithExisting() {
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option(ProductOptionStatus.ON_SALE, 5)));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product(ProductSaleStatus.ON_SALE)));
        when(cartItemRepository.findByMemberIdAndProductOptionId(ME, OPTION)).thenReturn(Optional.of(item(1L, ME, 4)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.add(ME, new CartAddRequest(OPTION, 2)));

        assertEquals(ErrorCode.OUT_OF_STOCK, e.getErrorCode());
        assertEquals("남은 재고는 5개입니다. (장바구니에 이미 4개)", e.getErrors().get(0).message());
    }

    @Test
    @DisplayName("합쳐서 99개를 넘으면 400")
    void addOverMaxQuantity() {
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option(ProductOptionStatus.ON_SALE, 500)));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product(ProductSaleStatus.ON_SALE)));
        when(cartItemRepository.findByMemberIdAndProductOptionId(ME, OPTION)).thenReturn(Optional.of(item(1L, ME, 98)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.add(ME, new CartAddRequest(OPTION, 2)));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals("quantity", e.getErrors().get(0).field());
    }

    @Test
    @DisplayName("담기 성공: 한도(재고와 99 중 작은 값)를 DB에 넘기고, 담긴 줄을 현재 단가로 돌려준다")
    void addSuccess() {
        ProductOptionEntity option = option(ProductOptionStatus.ON_SALE, 5);
        ProductEntity product = product(ProductSaleStatus.ON_SALE);
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product));
        when(cartItemRepository.findByMemberIdAndProductOptionId(ME, OPTION))
                .thenReturn(Optional.of(item(1L, ME, 1)))   // 담기 전: 1개
                .thenReturn(Optional.of(item(1L, ME, 3)));  // 담은 뒤: 3개
        when(cartItemRepository.addOrMerge(eq(ME), eq(OPTION), eq(2), eq(5), any())).thenReturn(1);
        stubLine(product, option);

        CartItemDto line = cartService.add(ME, new CartAddRequest(OPTION, 2));

        assertEquals(3, line.quantity());
        assertEquals(32000L, line.unitPrice());
        assertEquals(CartItemStatus.AVAILABLE, line.status());
        assertTrue(line.purchasable());
    }

    @Test
    @DisplayName("확인 뒤 다른 요청이 먼저 담아서 DB 한도에 걸리면 409 OUT_OF_STOCK")
    void addRaceHitsLimit() {
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option(ProductOptionStatus.ON_SALE, 5)));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product(ProductSaleStatus.ON_SALE)));
        when(cartItemRepository.findByMemberIdAndProductOptionId(ME, OPTION)).thenReturn(Optional.empty());
        when(cartItemRepository.addOrMerge(eq(ME), eq(OPTION), eq(3), eq(5), any())).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.add(ME, new CartAddRequest(OPTION, 3)));

        assertEquals(ErrorCode.OUT_OF_STOCK, e.getErrorCode());
    }

    @Test
    @DisplayName("남의 장바구니 항목 수량은 못 바꾼다 (403)")
    void changeOthersItem() {
        when(cartItemRepository.findById(1L)).thenReturn(Optional.of(item(1L, OTHER, 1)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.changeQuantity(ME, 1L, new CartQuantityRequest(2)));

        assertEquals(ErrorCode.FORBIDDEN, e.getErrorCode());
    }

    @Test
    @DisplayName("판매 중지된 상품은 수량 변경 409")
    void changeStopped() {
        when(cartItemRepository.findById(1L)).thenReturn(Optional.of(item(1L, ME, 1)));
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option(ProductOptionStatus.ON_SALE, 5)));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product(ProductSaleStatus.STOPPED)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> cartService.changeQuantity(ME, 1L, new CartQuantityRequest(2)));

        assertEquals(ErrorCode.NOT_PURCHASABLE, e.getErrorCode());
        assertEquals("판매 중지된 상품입니다.", e.getErrors().get(0).message());
    }

    @Test
    @DisplayName("수량 변경 성공: 엔티티 수량이 바뀌고 새 줄을 돌려준다")
    void changeSuccess() {
        CartItemEntity item = item(1L, ME, 1);
        ProductOptionEntity option = option(ProductOptionStatus.ON_SALE, 5);
        ProductEntity product = product(ProductSaleStatus.ON_SALE);
        when(cartItemRepository.findById(1L)).thenReturn(Optional.of(item));
        when(productOptionRepository.findById(OPTION)).thenReturn(Optional.of(option));
        when(productRepository.findById(PRODUCT)).thenReturn(Optional.of(product));
        stubLine(product, option);

        CartItemDto line = cartService.changeQuantity(ME, 1L, new CartQuantityRequest(5));

        assertEquals(5, item.getQuantity());
        assertEquals(5, line.quantity());
    }

    @Test
    @DisplayName("장바구니 조회: 삭제된 옵션 줄도 보여 주고 살 수 없다고 표시, 수량 합계 계산")
    void getCartShowsUnavailable() {
        CartItemEntity ok = item(1L, ME, 2);
        CartItemEntity gone = TestEntities.create(CartItemEntity.class,
                "cartItemId", 2L, "memberId", ME, "productOptionId", 999L, "quantity", 1);
        ProductOptionEntity option = option(ProductOptionStatus.ON_SALE, 5);
        when(cartItemRepository.findByMemberIdOrderByCreatedAtDescCartItemIdDesc(ME)).thenReturn(List.of(ok, gone));
        when(productOptionRepository.findAllById(List.of(OPTION, 999L))).thenReturn(List.of(option));
        when(productQueryRepository.findAllWithBrand(List.of(PRODUCT))).thenReturn(List.of(product(ProductSaleStatus.ON_SALE)));

        CartDto cart = cartService.getCart(ME);

        assertEquals(3, cart.totalQuantity());
        assertEquals(CartItemStatus.AVAILABLE, cart.items().get(0).status());
        assertEquals(CartItemStatus.DELETED, cart.items().get(1).status());
        assertFalse(cart.items().get(1).purchasable());
    }

    @Test
    @DisplayName("삭제: 중복 번호는 한 번만, 빈 목록은 400")
    void delete() {
        cartService.delete(ME, List.of(1L, 2L, 1L));
        verify(cartItemRepository).deleteMine(ME, List.of(1L, 2L));

        BusinessException e = assertThrows(BusinessException.class, () -> cartService.delete(ME, List.of()));
        assertEquals("ids", e.getErrors().get(0).field());
        verify(cartItemRepository, never()).deleteMine(eq(OTHER), anyList());
    }
}
