package com.team.lifestyle.dto;

import com.team.lifestyle.entity.TagEntity;

// 관리자 태그 하나 (F-ADM-14). productCount = 이 태그가 붙은 상품 수 (삭제된 상품 제외)
public record AdminTagDto(Long tagId, Long tagGroupId, String tagName, boolean enabled, long productCount) {

    public static AdminTagDto of(TagEntity tag, long productCount) {
        return new AdminTagDto(tag.getTagId(), tag.getTagGroupId(), tag.getTagName(), "Y".equals(tag.getEnabled()),
                productCount);
    }
}
