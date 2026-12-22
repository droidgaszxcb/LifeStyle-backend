package com.team.lifestyle.dto;

// PUT /api/admin/categories/{categoryId}/tag-groups 본문의 한 줄. isRequired를 빼면 선택(false)
public record CategoryTagGroupRequest(Long tagGroupId, Boolean isRequired) {
}
