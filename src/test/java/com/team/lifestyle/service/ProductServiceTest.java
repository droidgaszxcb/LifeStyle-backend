package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.ProductSearchCondition;
import com.team.lifestyle.dto.ProductListDto;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.ProductImageRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductTagRepository;
import com.team.lifestyle.repository.ProductTagRepository.ProductTagName;
import com.team.lifestyle.repository.WishlistRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductQueryRepository productQueryRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private WishlistRepository wishlistRepository;
    @Mock
    private ProductTagRepository productTagRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    @DisplayName("최소 가격이 최대 가격보다 크면 INVALID_INPUT이고, 검색은 하지 않는다")
    void rejectsMinPriceGreaterThanMax() {
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setMinPrice(50000L);
        condition.setMaxPrice(10000L);

        BusinessException e = assertThrows(BusinessException.class, () -> productService.getProducts(condition, null));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        FieldErrorDto error = e.getErrors().get(0);
        assertEquals("minPrice", error.field());
        assertEquals("maxPrice보다 클 수 없습니다.", error.message());
        verifyNoInteractions(productQueryRepository);
    }

    @Test
    @DisplayName("가구 치수가 음수면 INVALID_INPUT이다")
    void rejectsNegativeSize() {
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setMaxWidth(-1);

        BusinessException e = assertThrows(BusinessException.class, () -> productService.getProducts(condition, null));

        assertEquals("maxWidth", e.getErrors().get(0).field());
        assertEquals("0 이상이어야 합니다.", e.getErrors().get(0).message());
    }

    @Test
    @DisplayName("공백만 있는 키워드는 조건 없음(null)으로, 색상은 앞뒤 공백을 지운다")
    void trimsKeywordAndColor() {
        when(productQueryRepository.search(any(), any(), any(), any())).thenReturn(Page.empty());
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setKeyword("   ");
        condition.setColor(List.of(" 블랙 "));

        productService.getProducts(condition, null);

        assertNull(condition.getKeyword());
        assertEquals(List.of("블랙"), condition.getColor());
    }

    @Test
    @DisplayName("여러 개 고른 조건은 빈 값과 중복을 빼고, 남은 게 없으면 조건 없음(null)이다")
    void cleansMultiSelect() {
        when(productQueryRepository.search(any(), any(), any(), any())).thenReturn(Page.empty());
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setColor(List.of("블랙", " 화이트", "블랙", ""));
        condition.setSizeId(Arrays.asList(1L, null, 2L, 1L));
        condition.setBrandId(List.of());

        productService.getProducts(condition, null);

        assertEquals(List.of("블랙", "화이트"), condition.getColor());
        assertEquals(List.of(1L, 2L), condition.getSizeId());
        assertNull(condition.getBrandId());
        assertNull(condition.getMaterialId());
    }

    @Test
    @DisplayName("기본색 목록에 없는 색상(자세한 이름 포함)이면 INVALID_INPUT이다")
    void rejectsUnknownColor() {
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setColor(List.of("블랙", "라이트 블루")); // 하나라도 틀리면 거절

        BusinessException e = assertThrows(BusinessException.class, () -> productService.getProducts(condition, null));

        assertEquals("color", e.getErrors().get(0).field());
        verifyNoInteractions(productQueryRepository);
    }

    @Test
    @DisplayName("카테고리를 고르면 그 카테고리 + 바로 아래 하위 카테고리 번호를 쓴다")
    void findCategoryIdsIncludesChildren() {
        when(categoryRepository.findByParentCategoryId(1L)).thenReturn(List.of(
                TestEntities.create(CategoryEntity.class, "categoryId", 4L),
                TestEntities.create(CategoryEntity.class, "categoryId", 5L)));

        assertEquals(List.of(1L, 4L, 5L), productService.findCategoryIds(1L));
        assertNull(productService.findCategoryIds(null));
    }

    @Test
    @DisplayName("로그인 회원이면 카드에 찜 여부(wished)를 표시한다 (찜 조회는 한 번에)")
    void toCardsMarksWished() {
        List<ProductEntity> products = List.of(
                TestEntities.create(ProductEntity.class, "productId", 1L),
                TestEntities.create(ProductEntity.class, "productId", 2L));
        when(wishlistRepository.findWishedProductIds(5L, List.of(1L, 2L))).thenReturn(List.of(2L));

        List<ProductListDto> cards = productService.toCards(products, 5L);

        assertFalse(cards.get(0).isWished());
        assertTrue(cards.get(1).isWished());
    }

    @Test
    @DisplayName("비로그인이면 찜을 조회하지 않고 모두 wished=false")
    void toCardsWithoutLogin() {
        List<ProductListDto> cards = productService.toCards(
                List.of(TestEntities.create(ProductEntity.class, "productId", 1L)), null);

        assertFalse(cards.get(0).isWished());
        verifyNoInteractions(wishlistRepository);
    }

    @Test
    @DisplayName("카드마다 태그 이름을 붙인다: 상품 번호들로 한 번에 조회하고, 쿼리 순서를 지키며, 태그 없는 상품은 빈 배열")
    void toCardsAddsTags() {
        List<ProductEntity> products = List.of(
                TestEntities.create(ProductEntity.class, "productId", 1L),
                TestEntities.create(ProductEntity.class, "productId", 2L),
                TestEntities.create(ProductEntity.class, "productId", 3L));
        when(productTagRepository.findEnabledTagNames(List.of(1L, 2L, 3L))).thenReturn(List.of(
                tagRow(1L, "캐주얼"), tagRow(1L, "오버핏"), tagRow(1L, "데일리"), tagRow(3L, "모던")));

        List<ProductListDto> cards = productService.toCards(products, null);

        assertEquals(List.of("캐주얼", "오버핏", "데일리"), cards.get(0).getTags());
        assertEquals(List.of(), cards.get(1).getTags());
        assertEquals(List.of("모던"), cards.get(2).getTags());
        verify(productTagRepository).findEnabledTagNames(List.of(1L, 2L, 3L));
    }

    @Test
    @DisplayName("상품이 없으면 태그를 조회하지 않는다")
    void toCardsWithoutProductsSkipsTags() {
        assertTrue(productService.toCards(List.of(), 5L).isEmpty());
        verifyNoInteractions(productTagRepository);
    }

    private static ProductTagName tagRow(Long productId, String tagName) {
        return new ProductTagName() {
            @Override
            public Long getProductId() {
                return productId;
            }

            @Override
            public String getTagName() {
                return tagName;
            }
        };
    }
}
