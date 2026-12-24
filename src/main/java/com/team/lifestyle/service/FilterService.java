package com.team.lifestyle.service;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.FilterOptionsDto;
import com.team.lifestyle.dto.FilterOptionsDto.BrandOption;
import com.team.lifestyle.dto.FilterOptionsDto.MaterialOption;
import com.team.lifestyle.dto.FilterOptionsDto.SizeOption;
import com.team.lifestyle.entity.BrandEntity;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.MaterialEntity;
import com.team.lifestyle.enums.ProductColor;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.BrandRepository;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.MaterialRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.SizeRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FilterService {

    private static final String COMMON_TYPE = "COMMON";
    private static final String FURNITURE_TYPE = "FURNITURE";

    private final ProductService productService;
    private final ProductQueryRepository productQueryRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final SizeRepository sizeRepository;
    private final MaterialRepository materialRepository;

    // categoryId: 상품 목록에서 고른 카테고리 (없으면 전체 기준)
    @Transactional(readOnly = true)
    public FilterOptionsDto getFilterOptions(Long categoryId) {
        CategoryEntity topCategory = categoryId == null ? null : findTopCategory(categoryId);

        return new FilterOptionsDto(
                findBrands(categoryId),
                findSizes(topCategory),
                findMaterials(topCategory),
                ProductColor.displayNames());
    }

    // 고른 카테고리(하위 포함)에 보이는 상품이 있는 브랜드만 (예: 가구 화면에 의류 브랜드가 나오지 않게)
    private List<BrandOption> findBrands(Long categoryId) {
        List<Long> categoryIds = productService.findCategoryIds(categoryId);
        List<Long> brandIds = productQueryRepository.findBrandIdsWithProducts(categoryIds, ProductService.VISIBLE_STATUSES);

        // 이름의 가나다순 정렬은 Java에서 한다 (DB 정렬 규칙(en_US)으로는 한글 순서가 어긋남)
        Collator korean = Collator.getInstance(Locale.KOREAN);
        return brandRepository.findAllById(brandIds).stream()
                .sorted(Comparator.comparing(BrandEntity::getBrandName, korean))
                .map(brand -> new BrandOption(brand.getBrandId(), brand.getBrandName()))
                .toList();
    }

    // 사이즈는 의류용. 가구 화면에서는 빈 목록 (가구는 가로·깊이·높이 mm로 찾음)
    private List<SizeOption> findSizes(CategoryEntity topCategory) {
        if (topCategory != null && FURNITURE_TYPE.equals(topCategory.getCategoryType())) {
            return List.of();
        }
        return sizeRepository.findAllByOrderBySizeIdAsc().stream()
                .map(size -> new SizeOption(size.getSizeId(), size.getSizeName()))
                .toList();
    }

    // 카테고리를 고르면 그 최상위 카테고리(의류·가구)의 소재 + "전체" 카테고리의 공통 소재
    private List<MaterialOption> findMaterials(CategoryEntity topCategory) {
        List<MaterialEntity> materials;
        if (topCategory == null) {
            materials = materialRepository.findAllByOrderByMaterialIdAsc();
        } else {
            List<Long> categoryIds = new ArrayList<>();
            categoryIds.add(topCategory.getCategoryId());
            categoryRepository.findByCategoryType(COMMON_TYPE)
                    .forEach(common -> categoryIds.add(common.getCategoryId()));
            materials = materialRepository.findByCategoryIdInOrderByMaterialIdAsc(categoryIds);
        }

        return materials.stream()
                .map(material -> new MaterialOption(material.getMaterialId(), material.getMaterialName()))
                .toList();
    }

    // 하위 카테고리면 부모를 따라 올라가 최상위 카테고리를 찾는다
    private CategoryEntity findTopCategory(Long categoryId) {
        CategoryEntity category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "존재하지 않는 카테고리입니다."));

        while (category.getParentCategoryId() != null) {
            category = categoryRepository.findById(category.getParentCategoryId()).orElseThrow();
        }
        return category;
    }
}
