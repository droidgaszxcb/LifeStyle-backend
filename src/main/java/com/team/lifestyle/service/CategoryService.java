package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.CategoryDto;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.repository.CategoryRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private static final String COMMON_TYPE = "COMMON";

    private final CategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public List<CategoryDto> getCategoryTree() {
        List<CategoryEntity> categories = categoryRepository.findAllByOrderBySortOrderAsc();

        // 1. 번호로 바로 찾을 수 있게 DTO를 Map에 담는다 ("전체"는 제외)
        Map<Long, CategoryDto> dtoMap = new HashMap<>();
        for (CategoryEntity category : categories) {
            if (COMMON_TYPE.equals(category.getCategoryType())) {
                continue;
            }
            dtoMap.put(category.getCategoryId(), CategoryDto.from(category));
        }

        // 2. 부모의 children에 넣는다. 부모가 없으면 최상위
        List<CategoryDto> roots = new ArrayList<>();
        for (CategoryEntity category : categories) {
            CategoryDto dto = dtoMap.get(category.getCategoryId());
            if (dto == null) {
                continue;
            }

            Long parentId = category.getParentCategoryId();
            if (parentId == null) {
                roots.add(dto);
            } else {
                CategoryDto parent = dtoMap.get(parentId);
                if (parent != null) {
                    parent.getChildren().add(dto);
                }
            }
        }

        return roots;
    }
}