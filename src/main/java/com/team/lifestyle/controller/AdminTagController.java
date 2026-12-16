package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.AdminTagCreateRequest;
import com.team.lifestyle.dto.AdminTagDto;
import com.team.lifestyle.dto.AdminTagGroupCreateRequest;
import com.team.lifestyle.dto.AdminTagGroupDto;
import com.team.lifestyle.dto.AdminTagGroupUpdateRequest;
import com.team.lifestyle.dto.AdminTagUpdateDto;
import com.team.lifestyle.dto.AdminTagUpdateRequest;
import com.team.lifestyle.dto.CategoryTagGroupDto;
import com.team.lifestyle.dto.CategoryTagGroupRequest;
import com.team.lifestyle.service.AdminTagService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 관리자 태그·필수 분류. /api/admin/** 는 SecurityConfig에서 ADMIN만 (아니면 403, 비로그인 401)
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Tag(name = "관리자 - 태그·분류", description = "태그 목록·등록·수정·사용 중지, 태그 분류 추가·이름 수정, 카테고리별 필수 분류 (ADMIN만)")
public class AdminTagController {

    private final AdminTagService adminTagService;

    @Operation(summary = "태그 목록",
            description = "분류별로 묶어서. categoryId = 상품군(의류 1·가구 2·전체(공용) 3), tagGroupId = 분류 하나, "
                    + "enabled = true/false. 모두 선택. productCount = 붙은 상품 수(삭제 상품 제외)")
    @GetMapping("/tags")
    public List<AdminTagGroupDto> getTags(
            @RequestParam(name = "categoryId", required = false) Long categoryId,
            @RequestParam(name = "tagGroupId", required = false) Long tagGroupId,
            @RequestParam(name = "enabled", required = false) Boolean enabled) {
        return adminTagService.getTags(categoryId, tagGroupId, enabled);
    }

    @Operation(summary = "태그 등록",
            description = "{ tagGroupId, tagName }. 이름은 앞뒤 공백 빼고 1~100자. 같은 분류에 같은 이름 409, 없는 분류 404. 201")
    @PostMapping("/tags")
    public ResponseEntity<AdminTagDto> create(@RequestBody(required = false) AdminTagCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminTagService.create(request));
    }

    @Operation(summary = "태그 수정·사용 중지",
            description = "{ tagName, enabled } 중 바꿀 것만. 실제로 바뀌면 붙은 상품 수(affectedProducts)와 벡터를 다시 만들도록 "
                    + "표시한 수(vectorSyncRequested)를 돌려준다. 사용 중지해도 상품 연결은 남고 화면·검색에서만 빠진다. "
                    + "같은 분류에 같은 이름 409, 없는 태그 404")
    @PatchMapping("/tags/{tagId}")
    public AdminTagUpdateDto update(@PathVariable("tagId") Long tagId,
            @RequestBody(required = false) AdminTagUpdateRequest request) {
        return adminTagService.update(tagId, request);
    }

    @Operation(summary = "태그 분류 추가",
            description = "{ categoryId, groupName }. categoryId = 상품군(의류 1·가구 2·전체(공용) 3), 하위 카테고리면 400, 없는 카테고리 404. "
                    + "이름은 앞뒤 공백 빼고 1~100자, 상품군과 상관없이 전체에서 하나만 (겹치면 409 DUPLICATE_TAG_GROUP). 201")
    @PostMapping("/tag-groups")
    public ResponseEntity<AdminTagGroupDto> createGroup(@RequestBody(required = false) AdminTagGroupCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminTagService.createGroup(request));
    }

    @Operation(summary = "태그 분류 이름 수정",
            description = "{ groupName }. 분류 안의 태그와 상품 연결은 그대로. 이름이 겹치면 409 DUPLICATE_TAG_GROUP, 없는 분류 404. "
                    + "바뀐 분류를 태그 목록과 같은 모양으로 돌려준다")
    @PatchMapping("/tag-groups/{tagGroupId}")
    public AdminTagGroupDto renameGroup(@PathVariable("tagGroupId") Long tagGroupId,
            @RequestBody(required = false) AdminTagGroupUpdateRequest request) {
        return adminTagService.renameGroup(tagGroupId, request);
    }

    @Operation(summary = "필수 분류 조회",
            description = "카테고리에 지정된 분류 [{ tagGroupId, groupName, isRequired, tags: [{ tagId, tagName }] }]. "
                    + "tags는 사용 중인 태그만. 상품 등록·수정 양식에서 사용. 없는 카테고리 404")
    @GetMapping("/categories/{categoryId}/tag-groups")
    public List<CategoryTagGroupDto> getCategoryTagGroups(@PathVariable("categoryId") Long categoryId) {
        return adminTagService.getCategoryTagGroups(categoryId);
    }

    @Operation(summary = "필수 분류 지정",
            description = "[{ tagGroupId, isRequired }]로 전체 교체 ([]면 모두 해제). 하위 카테고리(티셔츠·소파 등)에만, "
                    + "그 상품군의 분류나 공용 분류만. 바뀐 결과를 돌려준다")
    @PutMapping("/categories/{categoryId}/tag-groups")
    public List<CategoryTagGroupDto> replaceCategoryTagGroups(@PathVariable("categoryId") Long categoryId,
            @RequestBody(required = false) List<CategoryTagGroupRequest> request) {
        return adminTagService.replaceCategoryTagGroups(categoryId, request);
    }
}
