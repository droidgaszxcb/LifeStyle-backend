package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.ProductDetailDto;
import com.team.lifestyle.dto.ProductDetailDto.BrandInfo;
import com.team.lifestyle.dto.ProductDetailDto.CategoryInfo;
import com.team.lifestyle.dto.ProductDetailDto.ColorInfo;
import com.team.lifestyle.dto.ProductDetailDto.ImageInfo;
import com.team.lifestyle.dto.ProductDetailDto.MaterialInfo;
import com.team.lifestyle.dto.ProductDetailDto.MeasureGroup;
import com.team.lifestyle.dto.ProductDetailDto.MeasureItem;
import com.team.lifestyle.dto.ProductDetailDto.OptionInfo;
import com.team.lifestyle.dto.ProductDetailDto.TagGroupInfo;
import com.team.lifestyle.dto.ProductDetailDto.TagInfo;
import com.team.lifestyle.dto.RatingSummaryDto;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.FurnitureSpecEntity;
import com.team.lifestyle.entity.MaterialEntity;
import com.team.lifestyle.entity.MeasureEntity;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductImageEntity;
import com.team.lifestyle.entity.ProductMaterialEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ProductTagEntity;
import com.team.lifestyle.entity.SizeEntity;
import com.team.lifestyle.entity.TagEntity;
import com.team.lifestyle.entity.TagGroupEntity;
import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.FurnitureSpecRepository;
import com.team.lifestyle.repository.MaterialRepository;
import com.team.lifestyle.repository.MeasureRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductImageRepository;
import com.team.lifestyle.repository.ProductMaterialRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ProductTagRepository;
import com.team.lifestyle.repository.SizeRepository;
import com.team.lifestyle.repository.TagGroupRepository;
import com.team.lifestyle.repository.TagRepository;
import com.team.lifestyle.repository.WishlistRepository;

import lombok.RequiredArgsConstructor;

// 상품 상세: 상품 하나에 딸린 여러 테이블(옵션·색상·실측·소재·이미지·태그·찜)을 모아서 하나의 응답으로 만든다
@Service
@RequiredArgsConstructor
public class ProductDetailService {

    private static final String ENABLED = "Y";

    private final ProductRepository productRepository;
    private final ProductQueryRepository productQueryRepository;
    private final CategoryRepository categoryRepository;
    private final ProductOptionRepository productOptionRepository;
    private final ProductColorRepository productColorRepository;
    private final SizeRepository sizeRepository;
    private final FurnitureSpecRepository furnitureSpecRepository;
    private final MeasureRepository measureRepository;
    private final ProductMaterialRepository productMaterialRepository;
    private final MaterialRepository materialRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductTagRepository productTagRepository;
    private final TagRepository tagRepository;
    private final TagGroupRepository tagGroupRepository;
    private final WishlistRepository wishlistRepository;

    // 이미지 주소 앞부분 (로컬: /images/). 공통 이미지 주소 클래스가 생기면 그쪽으로 옮긴다
    @Value("${app.image.base-url}")
    private String imageBaseUrl;

    // memberId: 로그인한 회원 번호 (비로그인이면 null)
    @Transactional(readOnly = true)
    public ProductDetailDto getProduct(Long productId, Long memberId) {
        ProductEntity product = productRepository.findById(productId)
                .filter(p -> p.getSaleStatus() != ProductSaleStatus.DELETED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        // 상품이 판매 중일 때만 옵션을 고를 수 있다 (품절·판매 중지 상품은 전부 선택 불가)
        boolean productOnSale = product.getSaleStatus() == ProductSaleStatus.ON_SALE;

        List<ProductColorEntity> colors = productColorRepository.findByProductIdOrderByProductColorIdAsc(productId);
        List<ProductOptionEntity> options =
                productOptionRepository.findByProductIdAndEnabledOrderByProductOptionIdAsc(productId, ENABLED);
        List<MeasureEntity> measures = measureRepository.findByProductIdOrderBySizeIdAscMeasureIdAsc(productId);
        List<ProductImageEntity> images = productImageRepository.findByProductIdOrderBySortOrderAscProductImageIdAsc(productId);

        // 옵션·실측표가 쓰는 사이즈 이름을 한 번에 조회
        List<Long> sizeIds = new ArrayList<>();
        options.forEach(option -> sizeIds.add(option.getSizeId()));
        measures.forEach(measure -> sizeIds.add(measure.getSizeId()));
        Map<Long, String> sizeNames = toMap(sizeRepository.findAllById(distinctNonNull(sizeIds)),
                SizeEntity::getSizeId, SizeEntity::getSizeName);

        RatingSummaryDto rating = productQueryRepository.findRatingSummaries(List.of(productId))
                .getOrDefault(productId, RatingSummaryDto.EMPTY);

        return ProductDetailDto.builder()
                .productId(product.getProductId())
                .productName(product.getProductName())
                .description(product.getDescription())
                .basePrice(product.getBasePrice())
                .saleStatus(product.getSaleStatus())
                .soldOut(product.getSaleStatus() == ProductSaleStatus.SOLD_OUT)
                .category(toCategoryInfo(product.getCategoryId()))
                .brand(product.getBrand() == null ? null
                        : new BrandInfo(product.getBrand().getBrandId(), product.getBrand().getBrandName()))
                .averageRating(rating.averageRating())
                .reviewCount(rating.reviewCount())
                .materials(toMaterials(productId))
                .colors(colors.stream()
                        .filter(c -> options.stream().anyMatch(o -> c.getProductColorId().equals(o.getProductColorId())))
                        .map(c -> new ColorInfo(c.getProductColorId(), c.getColorName())).toList())
                .options(toOptions(product, options, colors, sizeNames, productOnSale))
                .measures(toMeasureGroups(measures, sizeNames))
                .images(toImages(images))
                .tagGroups(toTagGroups(productId))
                .fittingAvailable(hasImageType(images, ProductImageType.FITTING))
                .placementAvailable(hasImageType(images, ProductImageType.PLACEMENT))
                .wished(memberId != null && wishlistRepository.existsByMemberIdAndProductId(memberId, productId))
                .build();
    }

    private CategoryInfo toCategoryInfo(Long categoryId) {
        CategoryEntity category = categoryRepository.findById(categoryId).orElse(null);
        if (category == null) {
            return null;
        }
        CategoryEntity parent = category.getParentCategoryId() == null ? null
                : categoryRepository.findById(category.getParentCategoryId()).orElse(null);

        return new CategoryInfo(category.getCategoryId(), category.getCategoryName(), category.getCategoryType(),
                parent == null ? null : parent.getCategoryId(),
                parent == null ? null : parent.getCategoryName());
    }

    // 소재: 비율 큰 순 (가구처럼 비율이 없으면 이름순)
    private List<MaterialInfo> toMaterials(Long productId) {
        List<ProductMaterialEntity> productMaterials = productMaterialRepository.findByProductId(productId);
        Map<Long, String> materialNames = toMap(
                materialRepository.findAllById(productMaterials.stream().map(ProductMaterialEntity::getMaterialId).toList()),
                MaterialEntity::getMaterialId, MaterialEntity::getMaterialName);

        return productMaterials.stream()
                .map(pm -> new MaterialInfo(pm.getMaterialId(), materialNames.get(pm.getMaterialId()), pm.getMaterialRatio()))
                .sorted(Comparator.comparing(MaterialInfo::ratio, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(MaterialInfo::name, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private List<OptionInfo> toOptions(ProductEntity product, List<ProductOptionEntity> options,
            List<ProductColorEntity> colors, Map<Long, String> sizeNames, boolean productOnSale) {

        Map<Long, String> colorNames = toMap(colors, ProductColorEntity::getProductColorId, ProductColorEntity::getColorName);

        // 가구 치수 (옵션마다 최대 1개)
        List<Long> optionIds = options.stream().map(ProductOptionEntity::getProductOptionId).toList();
        Map<Long, FurnitureSpecEntity> specs = optionIds.isEmpty() ? Map.of()
                : toMap(furnitureSpecRepository.findByProductOptionIdIn(optionIds),
                        FurnitureSpecEntity::getProductOptionId, Function.identity());

        List<OptionInfo> result = new ArrayList<>();
        for (ProductOptionEntity option : options) {
            FurnitureSpecEntity spec = specs.get(option.getProductOptionId());
            boolean selectable = productOnSale
                    && option.getOptionStatus() == ProductOptionStatus.ON_SALE
                    && option.getStock() != null && option.getStock() > 0;

            result.add(new OptionInfo(
                    option.getProductOptionId(),
                    option.getOptionName(),
                    option.getProductColorId(),
                    colorNames.get(option.getProductColorId()),
                    option.getSizeId(),
                    sizeNames.get(option.getSizeId()),
                    spec == null ? null : spec.getWidthMm(),
                    spec == null ? null : spec.getDepthMm(),
                    spec == null ? null : spec.getHeightMm(),
                    product.getBasePrice() + option.getPriceAdjustment(),
                    option.getStock(),
                    option.getOptionStatus(),
                    selectable));
        }
        return result;
    }

    // 실측표: 사이즈별로 묶는다 (사이즈 번호 순 → 같은 사이즈 안에서는 등록 순)
    private List<MeasureGroup> toMeasureGroups(List<MeasureEntity> measures, Map<Long, String> sizeNames) {
        Map<Long, List<MeasureItem>> itemsBySize = new LinkedHashMap<>();
        for (MeasureEntity measure : measures) {
            itemsBySize.computeIfAbsent(measure.getSizeId(), sizeId -> new ArrayList<>())
                    .add(new MeasureItem(measure.getMeasureCode(), measure.getMeasureValue()));
        }

        List<MeasureGroup> groups = new ArrayList<>();
        itemsBySize.forEach((sizeId, items) -> groups.add(new MeasureGroup(sizeId, sizeNames.get(sizeId), items)));
        return groups;
    }

    // 이미지: 종류 순(MAIN → DETAIL → FITTING → PLACEMENT) → 같은 종류 안에서는 sortOrder 순
    private List<ImageInfo> toImages(List<ProductImageEntity> images) {
        return images.stream()
                .sorted(Comparator.comparing(ProductImageEntity::getImageType))
                .map(image -> new ImageInfo(image.getProductImageId(), image.getImageType(),
                        imageBaseUrl + image.getImagePath(), image.getProductColorId(),
                        image.getProductOptionId(), image.getSortOrder()))
                .toList();
    }

    // 태그: 분류(태그 그룹)별로 묶는다. 사용 중지된 태그(enabled = 'N')는 제외
    private List<TagGroupInfo> toTagGroups(Long productId) {
        List<Long> tagIds = productTagRepository.findByProductId(productId).stream()
                .map(ProductTagEntity::getTagId)
                .toList();
        List<TagEntity> tags = tagRepository.findAllById(tagIds).stream()
                .filter(tag -> ENABLED.equals(tag.getEnabled()))
                .sorted(Comparator.comparing(TagEntity::getTagGroupId).thenComparing(TagEntity::getTagId))
                .toList();
        Map<Long, String> groupNames = toMap(
                tagGroupRepository.findAllById(distinctNonNull(tags.stream().map(TagEntity::getTagGroupId).toList())),
                TagGroupEntity::getTagGroupId, TagGroupEntity::getGroupName);

        Map<Long, List<TagInfo>> tagsByGroup = new LinkedHashMap<>();
        for (TagEntity tag : tags) {
            tagsByGroup.computeIfAbsent(tag.getTagGroupId(), groupId -> new ArrayList<>())
                    .add(new TagInfo(tag.getTagId(), tag.getTagName()));
        }

        List<TagGroupInfo> groups = new ArrayList<>();
        tagsByGroup.forEach((groupId, groupTags) -> groups.add(new TagGroupInfo(groupId, groupNames.get(groupId), groupTags)));
        return groups;
    }

    private boolean hasImageType(List<ProductImageEntity> images, ProductImageType type) {
        return images.stream().anyMatch(image -> image.getImageType() == type);
    }

    private List<Long> distinctNonNull(List<Long> ids) {
        return ids.stream().filter(id -> id != null).distinct().toList();
    }

    // 목록 → 번호로 찾는 Map
    private <E, V> Map<Long, V> toMap(List<E> list, Function<E, Long> keyMapper, Function<E, V> valueMapper) {
        return list.stream().collect(Collectors.toMap(keyMapper, valueMapper, (first, second) -> first));
    }
}
