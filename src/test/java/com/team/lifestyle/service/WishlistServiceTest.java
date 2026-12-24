package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ProductListDto;
import com.team.lifestyle.dto.WishlistItemDto;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.WishlistEntity;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.WishlistRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class WishlistServiceTest {

    private static final Long ME = 2L;

    @Mock private WishlistRepository wishlistRepository;
    @Mock private ProductRepository productRepository;
    @Mock private ProductQueryRepository productQueryRepository;
    @Mock private ProductService productService;

    @InjectMocks
    private WishlistService wishlistService;

    private ProductEntity product(Long productId, ProductSaleStatus status) {
        return TestEntities.create(ProductEntity.class, "productId", productId, "saleStatus", status);
    }

    private WishlistEntity wish(Long productId, LocalDateTime createdAt) {
        return TestEntities.create(WishlistEntity.class,
                "wishlistId", productId * 10, "memberId", ME, "productId", productId, "createdAt", createdAt);
    }

    @Test
    @DisplayName("없는 상품을 찜하면 404이고, 저장하지 않는다")
    void addMissingProduct() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class, () -> wishlistService.add(ME, 99L));

        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, e.getErrorCode());
        verifyNoInteractions(wishlistRepository);
    }

    @Test
    @DisplayName("삭제된 상품을 찜하면 404이고, 저장하지 않는다")
    void addDeletedProduct() {
        when(productRepository.findById(6L)).thenReturn(Optional.of(product(6L, ProductSaleStatus.DELETED)));

        BusinessException e = assertThrows(BusinessException.class, () -> wishlistService.add(ME, 6L));

        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, e.getErrorCode());
        verifyNoInteractions(wishlistRepository);
    }

    @Test
    @DisplayName("판매 중지 상품도 찜할 수 있다 (이미 찜했어도 오류 없이 INSERT … ON CONFLICT DO NOTHING)")
    void addStoppedProduct() {
        when(productRepository.findById(13L)).thenReturn(Optional.of(product(13L, ProductSaleStatus.STOPPED)));
        when(wishlistRepository.insertIfAbsent(eq(ME), eq(13L), any())).thenReturn(0);

        wishlistService.add(ME, 13L);

        verify(wishlistRepository).insertIfAbsent(eq(ME), eq(13L), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("찜 해제는 로그인 회원 번호로만 지운다")
    void remove() {
        wishlistService.remove(ME, 13L);

        verify(wishlistRepository).deleteByMemberIdAndProductId(ME, 13L);
    }

    @Test
    @DisplayName("찜 목록은 찜한 순서(최신순)대로 카드 + 판매 상태 + 찜한 시각을 준다")
    void getWishlistKeepsWishOrder() {
        LocalDateTime newer = LocalDateTime.of(2026, 12, 10, 12, 0);
        LocalDateTime older = LocalDateTime.of(2026, 12, 1, 9, 0);
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(wishlistRepository.findVisibleByMemberId(ME, ProductSaleStatus.DELETED, pageRequest))
                .thenReturn(new PageImpl<>(List.of(wish(20L, newer), wish(10L, older)), pageRequest, 2));
        // 상품 조회 결과는 순서가 다를 수 있다 (IN 조회)
        ProductEntity p10 = product(10L, ProductSaleStatus.ON_SALE);
        ProductEntity p20 = product(20L, ProductSaleStatus.STOPPED);
        when(productQueryRepository.findAllWithBrand(List.of(20L, 10L))).thenReturn(List.of(p10, p20));
        ProductListDto card10 = card(10L);
        ProductListDto card20 = card(20L);
        when(productService.toCards(anyList(), eq(ME))).thenReturn(List.of(card10, card20));

        PageResponseDto<WishlistItemDto> result = wishlistService.getWishlist(ME, 1, 20);

        assertEquals(2, result.getTotalElements());
        WishlistItemDto first = result.getItems().get(0);
        assertSame(card20, first.product());
        assertEquals(ProductSaleStatus.STOPPED, first.saleStatus());
        assertEquals(newer, first.wishedAt());
        assertSame(card10, result.getItems().get(1).product());
    }

    @Test
    @DisplayName("page가 0이면 INVALID_INPUT이고, 조회하지 않는다")
    void rejectsBadPage() {
        BusinessException e = assertThrows(BusinessException.class, () -> wishlistService.getWishlist(ME, 0, 20));

        assertEquals("page", e.getErrors().get(0).field());
        verifyNoInteractions(wishlistRepository);
    }

    private ProductListDto card(Long productId) {
        ProductListDto card = mock(ProductListDto.class);
        when(card.getProductId()).thenReturn(productId);
        return card;
    }
}
