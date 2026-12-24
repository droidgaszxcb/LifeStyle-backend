package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CategoryDto;
import com.team.lifestyle.service.CategoryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
@Tag(name = "상품", description = "카테고리·상품 조회 API")
public class CategoryController {

    private final CategoryService categoryService;

    @Operation(summary = "카테고리 조회", description = "상위 카테고리 안에 하위 카테고리가 들어간 트리 구조로 반환. '전체' 카테고리는 제외")
    @GetMapping
    public List<CategoryDto> getCategories() {
        return categoryService.getCategoryTree();
    }
}