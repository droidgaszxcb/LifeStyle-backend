package com.team.lifestyle.dto;

import java.math.BigDecimal;
import java.util.List;

import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;

import lombok.Builder;
import lombok.Getter;

// 상품 상세 응답 (GET /api/products/{productId})
// 값이 많아서 @Builder로 만들고, 안쪽 목록 항목은 record로 정의한다
@Getter
@Builder
public class ProductDetailDto {

    private final Long productId;
    private final String productName;
    private final String description;
    private final Long basePrice;
    private final ProductSaleStatus saleStatus;
    private final boolean soldOut;

    private final CategoryInfo category;
    private final BrandInfo brand;

    private final double averageRating;
    private final long reviewCount;

    private final List<MaterialInfo> materials;
    private final List<ColorInfo> colors;
    private final List<OptionInfo> options;
    private final List<MeasureGroup> measures;
    private final List<ImageInfo> images;
    private final List<TagGroupInfo> tagGroups;

    // FITTING / PLACEMENT 이미지가 있으면 가상 피팅 / 가구 배치 가능
    private final boolean fittingAvailable;
    private final boolean placementAvailable;

    // 로그인한 회원이 찜했는지 (비로그인이면 false)
    private final boolean wished;

    // 상품의 카테고리와 그 상위 카테고리 (화면 위쪽 경로 표시: 의류 > 티셔츠)
    public record CategoryInfo(Long categoryId, String categoryName, String categoryType,
            Long parentCategoryId, String parentCategoryName) {
    }

    public record BrandInfo(Long brandId, String brandName) {
    }

    // ratio는 의류만 있음 (가구는 null)
    public record MaterialInfo(Long materialId, String name, BigDecimal ratio) {
    }

    public record ColorInfo(Long productColorId, String colorName) {
    }

    // price = 기본 가격 + 옵션 추가 금액. selectable = 지금 장바구니·구매에 고를 수 있는지
    public record OptionInfo(Long optionId, String optionName, Long productColorId, String color,
            Long sizeId, String sizeName, BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm,
            Long price, Integer stock, ProductOptionStatus status, boolean selectable) {
    }

    // 사이즈별 실측표
    public record MeasureGroup(Long sizeId, String sizeName, List<MeasureItem> items) {
    }

    public record MeasureItem(String measureCode, BigDecimal measureValue) {
    }

    // productColorId가 있으면 그 색상의 이미지, productOptionId가 있으면 그 옵션(가구 배치)의 이미지
    public record ImageInfo(Long productImageId, ProductImageType imageType, String imageUrl,
            Long productColorId, Long productOptionId, Integer sortOrder) {
    }

    // 분류별 태그 (예: 스타일 → 캐주얼, 미니멀)
    public record TagGroupInfo(Long tagGroupId, String groupName, List<TagInfo> tags) {
    }

    public record TagInfo(Long tagId, String tagName) {
    }
}
