package com.team.lifestyle.dto;

import java.util.List;

// 관리자 태그 목록 = 분류별로 묶은 태그 (F-ADM-14)
//   categoryId·categoryName: 분류가 속한 상품군 (의류 / 가구 / 전체 = 공용)
public record AdminTagGroupDto(
        Long tagGroupId,
        Long categoryId,
        String categoryName,
        String groupName,
        List<AdminTagDto> tags) {
}
