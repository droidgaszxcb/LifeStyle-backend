package com.team.lifestyle.dto;

// PATCH /api/admin/tags/{tagId} 본문. 바꿀 것만 보내면 된다 (둘 다 없으면 400)
//   tagName: 새 이름, enabled: false = 사용 중지 / true = 다시 사용
public record AdminTagUpdateRequest(String tagName, Boolean enabled) {
}
