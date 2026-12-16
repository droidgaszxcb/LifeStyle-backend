package com.team.lifestyle.dto;

// POST /api/admin/tag-groups 본문
//   categoryId: 상품군 (의류 1 / 가구 2 / 전체(공용) 3), groupName: 앞뒤 공백을 빼고 1~100자
public record AdminTagGroupCreateRequest(Long categoryId, String groupName) {
}
