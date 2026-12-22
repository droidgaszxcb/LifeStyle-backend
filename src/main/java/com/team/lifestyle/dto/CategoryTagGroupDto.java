package com.team.lifestyle.dto;

import java.util.List;

// 카테고리에 지정된 태그 분류 (F-ADM-15). 상품 등록·수정 양식에서 필수 분류를 표시할 때 사용
//   tags: 지금 사용 중인 태그만 (사용 중지 태그는 새로 고를 수 없어서 뺀다)
public record CategoryTagGroupDto(Long tagGroupId, String groupName, boolean isRequired, List<Tag> tags) {

    public record Tag(Long tagId, String tagName) {
    }
}
