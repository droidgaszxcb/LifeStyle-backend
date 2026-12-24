package com.team.lifestyle.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.FilterOptionsDto;
import com.team.lifestyle.service.FilterService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/filters")
@RequiredArgsConstructor
@Tag(name = "상품", description = "카테고리·상품 조회 API")
public class FilterController {

    private final FilterService filterService;

    @Operation(summary = "필터 선택지",
            description = "상품 목록 필터에 쓸 브랜드·사이즈·소재·색상 목록. "
                    + "categoryId를 주면 그 카테고리에 상품이 있는 브랜드, 그 최상위 카테고리(의류·가구)와 '전체'의 소재만 반환. "
                    + "가구 카테고리면 사이즈는 빈 목록. 색상은 서버의 정해진 목록")
    @GetMapping
    public FilterOptionsDto getFilterOptions(
            @RequestParam(name = "categoryId", required = false) Long categoryId) {
        return filterService.getFilterOptions(categoryId);
    }
}
