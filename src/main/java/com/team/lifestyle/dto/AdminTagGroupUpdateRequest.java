package com.team.lifestyle.dto;

// PATCH /api/admin/tag-groups/{tagGroupId} 본문. 이름만 바꿀 수 있다 (상품군은 바꿀 수 없음)
public record AdminTagGroupUpdateRequest(String groupName) {
}
