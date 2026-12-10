package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team.lifestyle.dto.CategoryDto;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.support.TestEntities;

// DB 없이 Repository를 가짜(Mock)로 바꿔서 Service 로직만 확인
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private CategoryService categoryService;

    private CategoryEntity category(Long id, Long parentId, String name, String type) {
        return TestEntities.create(CategoryEntity.class,
                "categoryId", id, "parentCategoryId", parentId, "categoryName", name, "categoryType", type);
    }

    @Test
    @DisplayName("최상위 카테고리 아래에 하위 카테고리를 넣고, '전체'(COMMON)는 뺀다")
    void buildsTreeWithoutCommon() {
        when(categoryRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of(
                category(1L, null, "의류", "CLOTHING"),
                category(2L, null, "가구", "FURNITURE"),
                category(3L, null, "전체", "COMMON"),
                category(4L, 1L, "티셔츠", "CLOTHING"),
                category(5L, 1L, "셔츠", "CLOTHING"),
                category(6L, 2L, "소파", "FURNITURE")));

        List<CategoryDto> tree = categoryService.getCategoryTree();

        assertEquals(2, tree.size());
        assertEquals("의류", tree.get(0).getCategoryName());
        assertEquals(List.of("티셔츠", "셔츠"),
                tree.get(0).getChildren().stream().map(CategoryDto::getCategoryName).toList());
        assertEquals("가구", tree.get(1).getCategoryName());
        assertEquals(1, tree.get(1).getChildren().size());
        assertTrue(tree.stream().noneMatch(c -> "COMMON".equals(c.getCategoryType())));
    }
}
