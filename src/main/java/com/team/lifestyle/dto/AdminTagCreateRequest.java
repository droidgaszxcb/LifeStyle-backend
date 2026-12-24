package com.team.lifestyle.dto;

// POST /api/admin/tags 본문. tagName은 앞뒤 공백을 빼고 1~100자
public record AdminTagCreateRequest(Long tagGroupId, String tagName) {
}
