package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team.lifestyle.dto.FilterOptionsDto;
import com.team.lifestyle.entity.BrandEntity;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.MaterialEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.BrandRepository;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.MaterialRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.SizeRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class FilterServiceTest {

    @Mock
    private ProductService productService;
    @Mock
    private ProductQueryRepository productQueryRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private BrandRepository brandRepository;
    @Mock
    private SizeRepository sizeRepository;
    @Mock
    private MaterialRepository materialRepository;

    @InjectMocks
    private FilterService filterService;

    private CategoryEntity category(Long id, Long parentId, String type) {
        return TestEntities.create(CategoryEntity.class,
                "categoryId", id, "parentCategoryId", parentId, "categoryType", type);
    }

    private BrandEntity brand(Long id, String name) {
        return TestEntities.create(BrandEntity.class, "brandId", id, "brandName", name);
    }

    @Test
    @DisplayName("가구 하위 카테고리: 사이즈는 빈 목록, 소재는 가구 + '전체', 브랜드는 가나다순")
    void furnitureCategory() {
        // 소파(6) → 부모 가구(2). "전체" 카테고리는 3번
        when(categoryRepository.findById(6L)).thenReturn(Optional.of(category(6L, 2L, "FURNITURE")));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(category(2L, null, "FURNITURE")));
        when(categoryRepository.findByCategoryType("COMMON")).thenReturn(List.of(category(3L, null, "COMMON")));
        when(materialRepository.findByCategoryIdInOrderByMaterialIdAsc(List.of(2L, 3L))).thenReturn(List.of(
                TestEntities.create(MaterialEntity.class, "materialId", 9L, "materialName", "원목"),
                TestEntities.create(MaterialEntity.class, "materialId", 14L, "materialName", "가죽")));

        List<Long> brandIds = List.of(5L, 6L, 7L);
        when(productService.findCategoryIds(6L)).thenReturn(List.of(6L));
        when(productQueryRepository.findBrandIdsWithProducts(any(), any())).thenReturn(brandIds);
        when(brandRepository.findAllById(brandIds)).thenReturn(List.of(
                brand(5L, "우드앤코"), brand(6L, "스틸하우스"), brand(7L, "소프트룸")));

        FilterOptionsDto result = filterService.getFilterOptions(6L);

        assertTrue(result.sizes().isEmpty());
        assertEquals(List.of("원목", "가죽"),
                result.materials().stream().map(FilterOptionsDto.MaterialOption::materialName).toList());
        assertEquals(List.of("소프트룸", "스틸하우스", "우드앤코"),
                result.brands().stream().map(FilterOptionsDto.BrandOption::brandName).toList());
        assertEquals(18, result.colors().size());
    }

    @Test
    @DisplayName("없는 카테고리 번호면 INVALID_INPUT이다")
    void unknownCategory() {
        when(categoryRepository.findById(999L)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class, () -> filterService.getFilterOptions(999L));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals("categoryId", e.getErrors().get(0).field());
    }
}
