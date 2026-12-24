package com.team.lifestyle.dto;

import java.util.ArrayList;
import java.util.List;

import com.team.lifestyle.entity.CategoryEntity;

import lombok.Getter;

@Getter
public class CategoryDto {

    private final Long categoryId;
    private final String categoryName;
    private final String categoryType;
    private final List<CategoryDto> children = new ArrayList<>();

    private CategoryDto(Long categoryId, String categoryName, String categoryType) {
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.categoryType = categoryType;
    }

    public static CategoryDto from(CategoryEntity entity) {
        return new CategoryDto(entity.getCategoryId(), entity.getCategoryName(), entity.getCategoryType());
    }
}