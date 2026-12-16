package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.team.lifestyle.dto.AdminTagCreateRequest;
import com.team.lifestyle.dto.AdminTagDto;
import com.team.lifestyle.dto.AdminTagGroupCreateRequest;
import com.team.lifestyle.dto.AdminTagGroupDto;
import com.team.lifestyle.dto.AdminTagGroupUpdateRequest;
import com.team.lifestyle.dto.AdminTagUpdateDto;
import com.team.lifestyle.dto.AdminTagUpdateRequest;
import com.team.lifestyle.dto.CategoryTagGroupRequest;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.CategoryTagGroupEntity;
import com.team.lifestyle.entity.TagEntity;
import com.team.lifestyle.entity.TagGroupEntity;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.CategoryTagGroupRepository;
import com.team.lifestyle.repository.ProductTagRepository;
import com.team.lifestyle.repository.TagGroupRepository;
import com.team.lifestyle.repository.TagRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class AdminTagServiceTest {

    @Mock private TagRepository tagRepository;
    @Mock private TagGroupRepository tagGroupRepository;
    @Mock private ProductTagRepository productTagRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private CategoryTagGroupRepository categoryTagGroupRepository;
    @Mock private VectorSyncMarker vectorSyncMarker;

    @InjectMocks
    private AdminTagService adminTagService;

    private TagGroupEntity group(Long id, Long categoryId, String name) {
        return TestEntities.create(TagGroupEntity.class, "tagGroupId", id, "categoryId", categoryId, "groupName", name);
    }

    private TagEntity tag(Long id, Long groupId, String name, String enabled) {
        return TestEntities.create(TagEntity.class, "tagId", id, "tagGroupId", groupId, "tagName", name, "enabled", enabled);
    }

    private CategoryEntity category(Long id, Long parentId, String name, String type) {
        return TestEntities.create(CategoryEntity.class, "categoryId", id, "parentCategoryId", parentId,
                "categoryName", name, "categoryType", type);
    }

    private ProductTagRepository.TagUsage usage(Long tagId, Long count) {
        return new ProductTagRepository.TagUsage() {
            public Long getTagId() { return tagId; }
            public Long getProductCount() { return count; }
        };
    }

    // ── 목록 ──

    @Test
    @DisplayName("목록: 분류별로 묶고 상품 수를 붙인다. 태그 없는 분류도 나오고, enabled=false면 사용 중지 태그만")
    void getTags() {
        when(tagGroupRepository.findByCategoryIdOrderByTagGroupIdAsc(1L))
                .thenReturn(List.of(group(1L, 1L, "스타일"), group(2L, 1L, "계절")));
        when(tagRepository.findByTagGroupIdInOrderByTagIdAsc(List.of(1L, 2L)))
                .thenReturn(List.of(tag(1L, 1L, "캐주얼", "Y"), tag(2L, 1L, "미니멀", "N")));
        when(productTagRepository.countProductsByTag(ProductSaleStatus.DELETED)).thenReturn(List.of(usage(1L, 12L)));
        when(categoryRepository.findAllById(List.of(1L))).thenReturn(List.of(category(1L, null, "의류", "CLOTHING")));

        List<AdminTagGroupDto> all = adminTagService.getTags(1L, null, null);
        assertEquals("의류", all.get(0).categoryName());
        assertEquals(2, all.get(0).tags().size());
        assertEquals(12, all.get(0).tags().get(0).productCount());
        assertEquals(0, all.get(0).tags().get(1).productCount());
        assertTrue(all.get(1).tags().isEmpty());

        List<AdminTagGroupDto> disabled = adminTagService.getTags(1L, null, false);
        assertEquals(List.of("미니멀"), disabled.get(0).tags().stream().map(AdminTagDto::tagName).toList());
    }

    // ── 등록 ──

    @Test
    @DisplayName("등록: 이름 앞뒤 공백을 빼고 사용 중으로 저장")
    void create() {
        when(tagGroupRepository.existsById(1L)).thenReturn(true);
        when(tagRepository.existsByTagGroupIdAndTagName(1L, "워크웨어")).thenReturn(false);
        when(tagRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        AdminTagDto result = adminTagService.create(new AdminTagCreateRequest(1L, "  워크웨어 "));

        assertEquals("워크웨어", result.tagName());
        assertTrue(result.enabled());
    }

    @Test
    @DisplayName("등록: 같은 이름 409, 동시에 넣다가 DB UNIQUE에 걸려도 409, 없는 분류 404")
    void createConflict() {
        when(tagGroupRepository.existsById(1L)).thenReturn(true);
        when(tagRepository.existsByTagGroupIdAndTagName(1L, "캐주얼")).thenReturn(true, false);
        when(tagRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq23_1"));

        assertEquals(ErrorCode.DUPLICATE_TAG, assertThrows(BusinessException.class,
                () -> adminTagService.create(new AdminTagCreateRequest(1L, "캐주얼"))).getErrorCode());
        assertEquals(ErrorCode.DUPLICATE_TAG, assertThrows(BusinessException.class,
                () -> adminTagService.create(new AdminTagCreateRequest(1L, "캐주얼"))).getErrorCode());

        when(tagGroupRepository.existsById(99L)).thenReturn(false);
        assertEquals(ErrorCode.TAG_GROUP_NOT_FOUND, assertThrows(BusinessException.class,
                () -> adminTagService.create(new AdminTagCreateRequest(99L, "새태그"))).getErrorCode());
    }

    @Test
    @DisplayName("등록: 분류 없음·빈 이름·101자는 DB 조회 없이 400")
    void createInvalid() {
        assertEquals("tagGroupId", assertThrows(BusinessException.class,
                () -> adminTagService.create(new AdminTagCreateRequest(null, "a"))).getErrors().get(0).field());
        assertEquals("tagName", assertThrows(BusinessException.class,
                () -> adminTagService.create(new AdminTagCreateRequest(1L, "  "))).getErrors().get(0).field());
        assertThrows(BusinessException.class, () -> adminTagService.create(new AdminTagCreateRequest(1L, "가".repeat(101))));
        verifyNoInteractions(tagRepository, tagGroupRepository);
    }

    // ── 수정 ──

    @Test
    @DisplayName("수정: 사용 중지하면 저장 → 붙은 상품 벡터 다시 만들기 표시, 상품 수와 표시 수를 돌려준다")
    void disable() {
        TagEntity tag = tag(5L, 2L, "겨울", "Y");
        when(tagRepository.findForUpdate(5L)).thenReturn(Optional.of(tag));
        when(productTagRepository.countProducts(5L, ProductSaleStatus.DELETED)).thenReturn(30L);
        when(vectorSyncMarker.markProductsWithTag(eq(5L), any())).thenReturn(4);

        AdminTagUpdateDto result = adminTagService.update(5L, new AdminTagUpdateRequest(null, false));

        assertFalse(result.tag().enabled());
        assertEquals("겨울", result.tag().tagName());
        assertEquals(30, result.affectedProducts());
        assertEquals(4, result.vectorSyncRequested());
        InOrder order = inOrder(tagRepository, vectorSyncMarker);
        order.verify(tagRepository).saveAndFlush(tag);
        order.verify(vectorSyncMarker).markProductsWithTag(eq(5L), any());
    }

    @Test
    @DisplayName("수정: 같은 값을 다시 보내면(두 번 클릭) 저장·벡터 표시 없이 영향 0")
    void unchanged() {
        when(tagRepository.findForUpdate(5L)).thenReturn(Optional.of(tag(5L, 2L, "겨울", "Y")));
        when(productTagRepository.countProducts(5L, ProductSaleStatus.DELETED)).thenReturn(30L);

        AdminTagUpdateDto result = adminTagService.update(5L, new AdminTagUpdateRequest(" 겨울 ", true));

        assertEquals(0, result.affectedProducts());
        assertEquals(30, result.tag().productCount());
        verify(tagRepository, never()).saveAndFlush(any());
        verifyNoInteractions(vectorSyncMarker);
    }

    @Test
    @DisplayName("수정: 같은 분류의 다른 태그 이름이면 409, 없는 태그 404, 바꿀 것이 없으면 400")
    void updateErrors() {
        when(tagRepository.findForUpdate(5L)).thenReturn(Optional.of(tag(5L, 2L, "겨울", "Y")));
        when(tagRepository.existsByTagGroupIdAndTagName(2L, "여름")).thenReturn(true);
        assertEquals(ErrorCode.DUPLICATE_TAG, assertThrows(BusinessException.class,
                () -> adminTagService.update(5L, new AdminTagUpdateRequest("여름", null))).getErrorCode());

        when(tagRepository.findForUpdate(999L)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.TAG_NOT_FOUND, assertThrows(BusinessException.class,
                () -> adminTagService.update(999L, new AdminTagUpdateRequest(null, false))).getErrorCode());

        assertEquals(ErrorCode.INVALID_INPUT, assertThrows(BusinessException.class,
                () -> adminTagService.update(5L, new AdminTagUpdateRequest(null, null))).getErrorCode());
        verifyNoInteractions(vectorSyncMarker);
    }

    // ── 분류 추가·이름 수정 ──

    @Test
    @DisplayName("분류 추가: 이름 앞뒤 공백을 빼고 상품군에 저장, 태그는 빈 목록")
    void createGroup() {
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(category(3L, null, "전체", "COMMON")));
        when(tagGroupRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        AdminTagGroupDto result = adminTagService.createGroup(new AdminTagGroupCreateRequest(3L, "  디자인 특징 "));

        assertEquals("디자인 특징", result.groupName());
        assertEquals(3L, result.categoryId());
        assertEquals("전체", result.categoryName());
        assertTrue(result.tags().isEmpty());
    }

    @Test
    @DisplayName("분류 추가: 상품군 없음·빈 이름·101자는 DB 조회 없이 400")
    void createGroupInvalid() {
        assertEquals("categoryId", assertThrows(BusinessException.class,
                () -> adminTagService.createGroup(null)).getErrors().get(0).field());
        assertEquals("categoryId", assertThrows(BusinessException.class,
                () -> adminTagService.createGroup(new AdminTagGroupCreateRequest(null, "a"))).getErrors().get(0).field());
        for (String name : Arrays.asList(null, "  ", "가".repeat(101))) {
            assertEquals("groupName", assertThrows(BusinessException.class,
                    () -> adminTagService.createGroup(new AdminTagGroupCreateRequest(1L, name))).getErrors().get(0).field());
        }
        verifyNoInteractions(categoryRepository, tagGroupRepository);
    }

    @Test
    @DisplayName("분류 추가: 하위 카테고리 400, 없는 카테고리 404, 같은 이름 409, 동시에 넣다가 DB UNIQUE에 걸려도 409")
    void createGroupErrors() {
        when(categoryRepository.findById(4L)).thenReturn(Optional.of(category(4L, 1L, "티셔츠", "TOP")));
        assertEquals("categoryId", assertThrows(BusinessException.class,
                () -> adminTagService.createGroup(new AdminTagGroupCreateRequest(4L, "두께감"))).getErrors().get(0).field());

        when(categoryRepository.findById(999L)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.CATEGORY_NOT_FOUND, assertThrows(BusinessException.class,
                () -> adminTagService.createGroup(new AdminTagGroupCreateRequest(999L, "두께감"))).getErrorCode());
        verify(tagGroupRepository, never()).saveAndFlush(any());

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category(1L, null, "의류", "CLOTHING")));
        when(tagGroupRepository.existsByGroupName("공간")).thenReturn(true, false);
        when(tagGroupRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq21_1"));
        for (int i = 0; i < 2; i++) {
            assertEquals(ErrorCode.DUPLICATE_TAG_GROUP, assertThrows(BusinessException.class,
                    () -> adminTagService.createGroup(new AdminTagGroupCreateRequest(1L, "공간"))).getErrorCode());
        }
    }

    @Test
    @DisplayName("분류 이름 수정: 저장하고 태그까지 담아 돌려준다. 벡터는 다시 만들지 않는다")
    void renameGroup() {
        TagGroupEntity group = group(2L, 1L, "계절");
        when(tagGroupRepository.findById(2L)).thenReturn(Optional.of(group));
        when(tagGroupRepository.saveAndFlush(group)).thenReturn(group);
        when(tagGroupRepository.findAllByOrderByTagGroupIdAsc()).thenReturn(List.of(group(1L, 1L, "스타일"), group));
        when(tagRepository.findByTagGroupIdInOrderByTagIdAsc(List.of(2L))).thenReturn(List.of(tag(6L, 2L, "봄", "Y")));
        when(categoryRepository.findAllById(List.of(1L))).thenReturn(List.of(category(1L, null, "의류", "CLOTHING")));

        AdminTagGroupDto result = adminTagService.renameGroup(2L, new AdminTagGroupUpdateRequest(" 시즌 "));

        assertEquals("시즌", result.groupName());
        assertEquals(List.of("봄"), result.tags().stream().map(AdminTagDto::tagName).toList());
        verify(tagGroupRepository).saveAndFlush(group);
        verifyNoInteractions(vectorSyncMarker);
    }

    @Test
    @DisplayName("분류 이름 수정: 같은 이름을 다시 보내면(두 번 클릭) 저장하지 않는다")
    void renameGroupUnchanged() {
        TagGroupEntity group = group(2L, 1L, "계절");
        when(tagGroupRepository.findById(2L)).thenReturn(Optional.of(group));
        when(tagGroupRepository.findAllByOrderByTagGroupIdAsc()).thenReturn(List.of(group));

        assertEquals("계절", adminTagService.renameGroup(2L, new AdminTagGroupUpdateRequest(" 계절 ")).groupName());
        verify(tagGroupRepository, never()).existsByGroupName(any());
        verify(tagGroupRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("분류 이름 수정: 빈 이름 400, 없는 분류 404, 다른 분류 이름이면 409 (이름은 바뀌지 않음), DB UNIQUE에 걸려도 409")
    void renameGroupErrors() {
        assertEquals("groupName", assertThrows(BusinessException.class,
                () -> adminTagService.renameGroup(2L, null)).getErrors().get(0).field());

        when(tagGroupRepository.findById(999L)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.TAG_GROUP_NOT_FOUND, assertThrows(BusinessException.class,
                () -> adminTagService.renameGroup(999L, new AdminTagGroupUpdateRequest("시즌"))).getErrorCode());

        TagGroupEntity group = group(2L, 1L, "계절");
        when(tagGroupRepository.findById(2L)).thenReturn(Optional.of(group));
        when(tagGroupRepository.existsByGroupName("공간")).thenReturn(true, false);
        assertEquals(ErrorCode.DUPLICATE_TAG_GROUP, assertThrows(BusinessException.class,
                () -> adminTagService.renameGroup(2L, new AdminTagGroupUpdateRequest("공간"))).getErrorCode());
        assertEquals("계절", group.getGroupName());

        when(tagGroupRepository.saveAndFlush(group)).thenThrow(new DataIntegrityViolationException("uq21_1"));
        assertEquals(ErrorCode.DUPLICATE_TAG_GROUP, assertThrows(BusinessException.class,
                () -> adminTagService.renameGroup(2L, new AdminTagGroupUpdateRequest("공간"))).getErrorCode());
    }

    // ── 필수 분류 ──

    @Test
    @DisplayName("필수 분류 조회: 지정 순서대로, 사용 중인 태그만")
    void getCategoryTagGroups() {
        when(categoryRepository.existsById(4L)).thenReturn(true);
        when(categoryTagGroupRepository.findByCategoryIdOrderByCategoryTagGroupIdAsc(4L)).thenReturn(List.of(
                CategoryTagGroupEntity.of(4L, 1L, true), CategoryTagGroupEntity.of(4L, 3L, false)));
        when(tagGroupRepository.findAllById(List.of(1L, 3L))).thenReturn(List.of(group(1L, 1L, "스타일"), group(3L, 1L, "핏")));
        when(tagRepository.findByTagGroupIdInOrderByTagIdAsc(List.of(1L, 3L))).thenReturn(List.of(
                tag(1L, 1L, "캐주얼", "Y"), tag(2L, 1L, "미니멀", "N"), tag(11L, 3L, "오버핏", "Y")));

        var result = adminTagService.getCategoryTagGroups(4L);

        assertEquals("스타일", result.get(0).groupName());
        assertTrue(result.get(0).isRequired());
        assertEquals(1, result.get(0).tags().size());
        assertFalse(result.get(1).isRequired());
    }

    @Test
    @DisplayName("필수 분류 지정: 잠금 → 지우기 → 넣기 순서, isRequired 빠지면 선택")
    void replace() {
        when(categoryRepository.findForUpdate(4L)).thenReturn(Optional.of(category(4L, 1L, "티셔츠", "TOP")));
        when(tagGroupRepository.findAllById(Set.of(1L, 8L))).thenReturn(List.of(group(1L, 1L, "스타일"), group(8L, 3L, "색감")));
        when(categoryRepository.findByCategoryType("COMMON")).thenReturn(List.of(category(3L, null, "전체", "COMMON")));
        when(categoryRepository.existsById(4L)).thenReturn(true);
        when(categoryTagGroupRepository.findByCategoryIdOrderByCategoryTagGroupIdAsc(4L)).thenReturn(List.of());

        adminTagService.replaceCategoryTagGroups(4L, List.of(new CategoryTagGroupRequest(1L, true),
                new CategoryTagGroupRequest(8L, null)));

        InOrder order = inOrder(categoryRepository, categoryTagGroupRepository);
        order.verify(categoryRepository).findForUpdate(4L);
        order.verify(categoryTagGroupRepository).deleteAllByCategoryId(4L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CategoryTagGroupEntity>> saved = ArgumentCaptor.forClass(List.class);
        order.verify(categoryTagGroupRepository).saveAll(saved.capture());
        assertEquals(List.of("Y", "N"), saved.getValue().stream().map(CategoryTagGroupEntity::getIsRequired).toList());
    }

    @Test
    @DisplayName("필수 분류 지정: 다른 상품군 분류·없는 분류는 줄마다 400, 아무것도 지우지 않는다")
    void replaceWrongGroups() {
        when(categoryRepository.findForUpdate(4L)).thenReturn(Optional.of(category(4L, 1L, "티셔츠", "TOP")));
        when(tagGroupRepository.findAllById(Set.of(5L, 99L))).thenReturn(List.of(group(5L, 2L, "인테리어 스타일")));
        when(categoryRepository.findByCategoryType("COMMON")).thenReturn(List.of(category(3L, null, "전체", "COMMON")));

        BusinessException e = assertThrows(BusinessException.class, () -> adminTagService.replaceCategoryTagGroups(4L,
                List.of(new CategoryTagGroupRequest(5L, true), new CategoryTagGroupRequest(99L, false))));

        assertEquals(List.of("[0].tagGroupId", "[1].tagGroupId"), e.getErrors().stream().map(f -> f.field()).toList());
        verify(categoryTagGroupRepository, never()).deleteAllByCategoryId(any());
        verify(categoryTagGroupRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("필수 분류 지정: 목록 없음·분류 번호 없음·같은 분류 두 번은 DB 조회 없이 400 / 상위 카테고리 400 / 없는 카테고리 404")
    void replaceInvalid() {
        assertThrows(BusinessException.class, () -> adminTagService.replaceCategoryTagGroups(4L, null));
        BusinessException rows = assertThrows(BusinessException.class, () -> adminTagService.replaceCategoryTagGroups(4L,
                Arrays.asList(new CategoryTagGroupRequest(null, true), new CategoryTagGroupRequest(1L, true),
                        new CategoryTagGroupRequest(1L, false))));
        assertEquals(List.of("[0].tagGroupId", "[2].tagGroupId"), rows.getErrors().stream().map(f -> f.field()).toList());
        verifyNoInteractions(categoryRepository, categoryTagGroupRepository);

        when(categoryRepository.findForUpdate(1L)).thenReturn(Optional.of(category(1L, null, "의류", "CLOTHING")));
        assertEquals("categoryId", assertThrows(BusinessException.class,
                () -> adminTagService.replaceCategoryTagGroups(1L, List.of())).getErrors().get(0).field());

        when(categoryRepository.findForUpdate(999L)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.CATEGORY_NOT_FOUND, assertThrows(BusinessException.class,
                () -> adminTagService.replaceCategoryTagGroups(999L, List.of())).getErrorCode());
    }
}
