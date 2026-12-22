package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AdminTagCreateRequest;
import com.team.lifestyle.dto.AdminTagDto;
import com.team.lifestyle.dto.AdminTagGroupCreateRequest;
import com.team.lifestyle.dto.AdminTagGroupDto;
import com.team.lifestyle.dto.AdminTagGroupUpdateRequest;
import com.team.lifestyle.dto.AdminTagUpdateDto;
import com.team.lifestyle.dto.AdminTagUpdateRequest;
import com.team.lifestyle.dto.CategoryTagGroupDto;
import com.team.lifestyle.dto.CategoryTagGroupRequest;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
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

import lombok.RequiredArgsConstructor;

// 관리자 태그 관리(F-ADM-14)와 카테고리별 필수 분류(F-ADM-15)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminTagService {

    // tblTag.tagName VARCHAR(100)
    private static final int MAX_TAG_NAME = 100;
    // tblTagGroup.groupName VARCHAR(100)
    private static final int MAX_GROUP_NAME = 100;
    // "전체" 카테고리의 종류. 이 카테고리에 속한 분류(공용)는 의류·가구 어디에나 지정할 수 있다
    private static final String COMMON = "COMMON";

    private final TagRepository tagRepository;
    private final TagGroupRepository tagGroupRepository;
    private final ProductTagRepository productTagRepository;
    private final CategoryRepository categoryRepository;
    private final CategoryTagGroupRepository categoryTagGroupRepository;
    private final VectorSyncMarker vectorSyncMarker;

    // 태그 목록: 분류별로 묶어서 (분류 번호 순, 태그 번호 순). 태그가 없는 분류도 보여 준다 (태그 추가 칸)
    //   categoryId = 상품군(의류 1·가구 2·전체 3), tagGroupId = 분류 하나, enabled = true/false. 모두 선택
    public List<AdminTagGroupDto> getTags(Long categoryId, Long tagGroupId, Boolean enabled) {
        List<TagGroupEntity> groups = categoryId == null ? tagGroupRepository.findAllByOrderByTagGroupIdAsc()
                : tagGroupRepository.findByCategoryIdOrderByTagGroupIdAsc(categoryId);
        if (tagGroupId != null) {
            groups = groups.stream().filter(g -> g.getTagGroupId().equals(tagGroupId)).toList();
        }
        if (groups.isEmpty()) {
            return List.of();
        }

        // 태그·상품 수·카테고리 이름을 종류별로 한 번씩만 조회
        List<TagEntity> tags = tagRepository.findByTagGroupIdInOrderByTagIdAsc(
                groups.stream().map(TagGroupEntity::getTagGroupId).toList());
        Map<Long, Long> productCounts = productTagRepository.countProductsByTag(ProductSaleStatus.DELETED).stream()
                .collect(Collectors.toMap(ProductTagRepository.TagUsage::getTagId,
                        ProductTagRepository.TagUsage::getProductCount));
        Map<Long, String> categoryNames = categoryRepository.findAllById(
                        groups.stream().map(TagGroupEntity::getCategoryId).distinct().toList()).stream()
                .collect(Collectors.toMap(CategoryEntity::getCategoryId, CategoryEntity::getCategoryName));

        Map<Long, List<AdminTagDto>> tagsByGroup = tags.stream()
                .filter(tag -> enabled == null || enabled == "Y".equals(tag.getEnabled()))
                .collect(Collectors.groupingBy(TagEntity::getTagGroupId,
                        Collectors.mapping(tag -> AdminTagDto.of(tag, productCounts.getOrDefault(tag.getTagId(), 0L)),
                                Collectors.toList())));

        return groups.stream().map(g -> new AdminTagGroupDto(g.getTagGroupId(), g.getCategoryId(),
                categoryNames.get(g.getCategoryId()), g.getGroupName(),
                tagsByGroup.getOrDefault(g.getTagGroupId(), List.of()))).toList();
    }

    // 태그 등록. 같은 분류에 같은 이름이면 409
    @Transactional
    public AdminTagDto create(AdminTagCreateRequest request) {
        // 1) 입력 검사 (DB 조회 전에)
        if (request == null || request.tagGroupId() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "tagGroupId", "태그 분류를 골라 주세요.");
        }
        String name = tagName(request.tagName());

        // 2) 분류가 있는지, 같은 이름이 없는지
        if (!tagGroupRepository.existsById(request.tagGroupId())) {
            throw new BusinessException(ErrorCode.TAG_GROUP_NOT_FOUND);
        }
        if (tagRepository.existsByTagGroupIdAndTagName(request.tagGroupId(), name)) {
            throw duplicate();
        }

        // 3) 저장. 동시에 같은 이름을 넣으면 DB의 UNIQUE(tagGroupId, tagName)가 한쪽을 막는다 → 409
        try {
            return AdminTagDto.of(tagRepository.saveAndFlush(TagEntity.create(request.tagGroupId(), name)), 0);
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
    }

    // 태그 이름 수정·사용 중지/재사용. 실제로 바뀌면 붙은 상품의 벡터를 다시 만들도록 표시하고 상품 수를 돌려준다
    @Transactional
    public AdminTagUpdateDto update(Long tagId, AdminTagUpdateRequest request) {
        // 1) 입력 검사
        if (request == null || (request.tagName() == null && request.enabled() == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "tagName", "바꿀 이름이나 사용 여부를 보내 주세요.");
        }
        String newName = request.tagName() == null ? null : tagName(request.tagName());

        // 2) 태그를 잠그고 찾기, 바뀌는 값 정리 (안 보낸 값은 그대로)
        //    저장할 때 이름과 사용 여부를 함께 다시 쓴다 → 안 잠그면 다른 관리자가 방금 한 사용 중지를 옛값으로 되돌릴 수 있다
        TagEntity tag = tagRepository.findForUpdate(tagId).orElseThrow(() -> new BusinessException(ErrorCode.TAG_NOT_FOUND));
        String name = newName == null ? tag.getTagName() : newName;
        boolean enabled = request.enabled() == null ? "Y".equals(tag.getEnabled()) : request.enabled();
        boolean renamed = !name.equals(tag.getTagName());
        boolean changed = renamed || enabled != "Y".equals(tag.getEnabled());
        if (renamed && tagRepository.existsByTagGroupIdAndTagName(tag.getTagGroupId(), name)) {
            throw duplicate();
        }

        long productCount = productTagRepository.countProducts(tagId, ProductSaleStatus.DELETED);
        if (!changed) {
            // 같은 값을 다시 보낸 경우 (두 번 클릭 등): 아무것도 바꾸지 않는다
            return new AdminTagUpdateDto(AdminTagDto.of(tag, productCount), 0, 0);
        }

        // 3) 저장 (동시에 같은 이름으로 바꾸면 UNIQUE가 막는다 → 409) + 벡터 다시 만들기 표시
        tag.update(name, enabled);
        try {
            tagRepository.saveAndFlush(tag);
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
        int marked = vectorSyncMarker.markProductsWithTag(tagId, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        return new AdminTagUpdateDto(AdminTagDto.of(tag, productCount), productCount, marked);
    }

    // 태그 분류 추가. 상품군(의류·가구·전체)에 붙이고, 이름은 전체 분류에서 하나만 (겹치면 409)
    @Transactional
    public AdminTagGroupDto createGroup(AdminTagGroupCreateRequest request) {
        // 1) 입력 검사 (DB 조회 전에)
        if (request == null || request.categoryId() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "상품군을 골라 주세요.");
        }
        String name = groupName(request.groupName());

        // 2) 상품군인지 (하위 카테고리에 만들면 필수 분류로 지정할 수 없는 분류가 된다), 같은 이름이 없는지
        CategoryEntity category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        if (category.getParentCategoryId() != null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "상품군(의류·가구·전체)에만 분류를 추가할 수 있습니다.");
        }
        if (tagGroupRepository.existsByGroupName(name)) {
            throw duplicateGroup();
        }

        // 3) 저장. 동시에 같은 이름을 넣으면 DB의 UNIQUE(groupName)가 한쪽을 막는다 → 409. 새 분류에는 아직 태그가 없다
        TagGroupEntity group = saveGroup(TagGroupEntity.create(category.getCategoryId(), name));
        return new AdminTagGroupDto(group.getTagGroupId(), category.getCategoryId(), category.getCategoryName(),
                group.getGroupName(), List.of());
    }

    // 태그 분류 이름 수정. 태그와 상품 연결은 그대로. 태그 이름이 바뀌는 것이 아니어서 벡터는 다시 만들지 않는다
    @Transactional
    public AdminTagGroupDto renameGroup(Long tagGroupId, AdminTagGroupUpdateRequest request) {
        String name = groupName(request == null ? null : request.groupName());
        TagGroupEntity group = tagGroupRepository.findById(tagGroupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TAG_GROUP_NOT_FOUND));

        // 같은 이름을 다시 보내면 (두 번 클릭 등) 저장하지 않고 지금 모습을 돌려준다
        if (!name.equals(group.getGroupName())) {
            if (tagGroupRepository.existsByGroupName(name)) {
                throw duplicateGroup();
            }
            group.rename(name);
            saveGroup(group);
        }
        return getTags(null, tagGroupId, null).get(0);
    }

    private TagGroupEntity saveGroup(TagGroupEntity group) {
        try {
            return tagGroupRepository.saveAndFlush(group);
        } catch (DataIntegrityViolationException e) {
            throw duplicateGroup();
        }
    }

    // 카테고리에 지정된 태그 분류와 필수 여부 (+ 지금 사용 중인 태그). 없는 카테고리 404
    public List<CategoryTagGroupDto> getCategoryTagGroups(Long categoryId) {
        if (!categoryRepository.existsById(categoryId)) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
        }
        List<CategoryTagGroupEntity> links = categoryTagGroupRepository.findByCategoryIdOrderByCategoryTagGroupIdAsc(categoryId);
        if (links.isEmpty()) {
            return List.of();
        }
        List<Long> groupIds = links.stream().map(CategoryTagGroupEntity::getTagGroupId).toList();
        Map<Long, String> groupNames = tagGroupRepository.findAllById(groupIds).stream()
                .collect(Collectors.toMap(TagGroupEntity::getTagGroupId, TagGroupEntity::getGroupName));
        Map<Long, List<CategoryTagGroupDto.Tag>> tagsByGroup = tagRepository.findByTagGroupIdInOrderByTagIdAsc(groupIds).stream()
                .filter(tag -> "Y".equals(tag.getEnabled()))
                .collect(Collectors.groupingBy(TagEntity::getTagGroupId,
                        Collectors.mapping(tag -> new CategoryTagGroupDto.Tag(tag.getTagId(), tag.getTagName()),
                                Collectors.toList())));

        return links.stream().map(link -> new CategoryTagGroupDto(link.getTagGroupId(),
                groupNames.get(link.getTagGroupId()), "Y".equals(link.getIsRequired()),
                tagsByGroup.getOrDefault(link.getTagGroupId(), List.of()))).toList();
    }

    // 필수 분류 지정: 보낸 목록으로 전체 교체 (빈 목록이면 모두 해제)
    // 상품을 등록하는 하위 카테고리(티셔츠·소파 등)에만, 그 상품군(의류·가구)의 분류나 공용 분류만 지정할 수 있다
    @Transactional
    public List<CategoryTagGroupDto> replaceCategoryTagGroups(Long categoryId, List<CategoryTagGroupRequest> request) {
        // 1) 입력 모양 검사: 목록 필수, 분류 번호 필수, 같은 분류 두 번 금지 (틀린 줄을 한 번에 알려 준다)
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "tagGroups", "분류 목록을 보내 주세요. 모두 해제하려면 [] 를 보내면 됩니다.");
        }
        List<FieldErrorDto> errors = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < request.size(); i++) {
            CategoryTagGroupRequest row = request.get(i);
            if (row == null || row.tagGroupId() == null) {
                errors.add(new FieldErrorDto("[" + i + "].tagGroupId", "분류 번호를 보내 주세요."));
            } else if (!seen.add(row.tagGroupId())) {
                errors.add(new FieldErrorDto("[" + i + "].tagGroupId", "같은 분류가 두 번 들어 있습니다."));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        // 2) 카테고리를 잠그고 확인: 같은 카테고리를 동시에 바꾸는 요청은 차례로 처리된다
        CategoryEntity category = categoryRepository.findForUpdate(categoryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        if (category.getParentCategoryId() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId",
                    "상품을 등록하는 하위 카테고리(티셔츠·소파 등)에만 지정할 수 있습니다.");
        }

        // 3) 분류가 있는지, 이 상품군에 맞는지 (의류 분류 → 의류 하위 카테고리만, 공용 분류 → 어디나)
        Map<Long, TagGroupEntity> groups = tagGroupRepository.findAllById(seen).stream()
                .collect(Collectors.toMap(TagGroupEntity::getTagGroupId, Function.identity()));
        Set<Long> commonCategoryIds = categoryRepository.findByCategoryType(COMMON).stream()
                .map(CategoryEntity::getCategoryId).collect(Collectors.toSet());
        for (int i = 0; i < request.size(); i++) {
            TagGroupEntity group = groups.get(request.get(i).tagGroupId());
            if (group == null) {
                errors.add(new FieldErrorDto("[" + i + "].tagGroupId", "없는 분류입니다: " + request.get(i).tagGroupId()));
            } else if (!Objects.equals(group.getCategoryId(), category.getParentCategoryId())
                    && !commonCategoryIds.contains(group.getCategoryId())) {
                errors.add(new FieldErrorDto("[" + i + "].tagGroupId",
                        "'" + group.getGroupName() + "' 분류는 이 카테고리의 상품군에 지정할 수 없습니다."));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        // 4) 지우고 새로 넣는다 (보낸 순서대로)
        categoryTagGroupRepository.deleteAllByCategoryId(categoryId);
        categoryTagGroupRepository.saveAll(request.stream()
                .map(row -> CategoryTagGroupEntity.of(categoryId, row.tagGroupId(), Boolean.TRUE.equals(row.isRequired())))
                .toList());
        categoryTagGroupRepository.flush();
        return getCategoryTagGroups(categoryId);
    }

    // 태그 이름: 앞뒤 공백 제거, 1~100자
    private String tagName(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "tagName", "태그 이름을 입력해 주세요.");
        }
        if (name.length() > MAX_TAG_NAME) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "tagName", "태그 이름은 " + MAX_TAG_NAME + "자까지 입력할 수 있습니다.");
        }
        return name;
    }

    // 태그 분류 이름: 앞뒤 공백 제거, 1~100자
    private String groupName(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "groupName", "분류 이름을 입력해 주세요.");
        }
        if (name.length() > MAX_GROUP_NAME) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "groupName", "분류 이름은 " + MAX_GROUP_NAME + "자까지 입력할 수 있습니다.");
        }
        return name;
    }

    private BusinessException duplicateGroup() {
        return new BusinessException(ErrorCode.DUPLICATE_TAG_GROUP, "groupName", "같은 이름의 태그 분류가 있습니다.");
    }

    private BusinessException duplicate() {
        return new BusinessException(ErrorCode.DUPLICATE_TAG, "tagName", "같은 분류에 같은 이름의 태그가 있습니다.");
    }
}
