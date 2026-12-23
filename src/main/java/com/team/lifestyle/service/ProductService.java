package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ProductListDto;
import com.team.lifestyle.dto.ProductSearchCondition;
import com.team.lifestyle.dto.RatingSummaryDto;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductImageEntity;
import com.team.lifestyle.enums.ProductColor;
import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.ProductImageRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductTagRepository;
import com.team.lifestyle.repository.ProductTagRepository.ProductTagName;
import com.team.lifestyle.repository.WishlistRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductService {

    // 목록에 보여 줄 판매 상태 (판매 중지·삭제 상품은 숨김)
    public static final List<ProductSaleStatus> VISIBLE_STATUSES =
            List.of(ProductSaleStatus.ON_SALE, ProductSaleStatus.SOLD_OUT);

    private final ProductQueryRepository productQueryRepository;
    private final ProductImageRepository productImageRepository;
    private final CategoryRepository categoryRepository;
    private final WishlistRepository wishlistRepository;
    private final ProductTagRepository productTagRepository;

    // 이미지 주소 앞부분 (로컬: /images/). 공통 이미지 주소 클래스가 생기면 그쪽으로 옮긴다
    @Value("${app.image.base-url}")
    private String imageBaseUrl;

    @Transactional(readOnly = true)
    // loginMemberId: 로그인한 회원 번호 (비로그인이면 null). 카드에 찜 여부 표시용
    public PageResponseDto<ProductListDto> getProducts(ProductSearchCondition condition, Long loginMemberId) {
        validate(condition);

        // 정렬은 ProductQueryRepository가 condition.sort로 처리하므로 여기서는 페이지만
        PageRequest pageRequest = PageResponseDto.toPageRequest(condition.getPage(), condition.getSize(), Sort.unsorted());
        List<Long> categoryIds = findCategoryIds(condition.getCategoryId());

        Page<ProductEntity> result = productQueryRepository.search(condition, categoryIds, VISIBLE_STATUSES, pageRequest);

        return PageResponseDto.from(result, cardMapper(result.getContent(), loginMemberId));
    }

    // 상품 Entity 목록 → 상품 카드 목록 (메인 페이지 등 페이지 없는 목록용)
    public List<ProductListDto> toCards(List<ProductEntity> products, Long loginMemberId) {
        return products.stream().map(cardMapper(products, loginMemberId)).toList();
    }

    // 상품들의 대표 이미지·평점·찜 여부를 한 번에 조회해 두고, 상품 하나를 카드로 바꾸는 함수를 돌려준다
    private Function<ProductEntity, ProductListDto> cardMapper(List<ProductEntity> products, Long loginMemberId) {
        List<Long> productIds = products.stream()
                .map(ProductEntity::getProductId)
                .toList();
        Map<Long, String> mainImageUrls = findMainImageUrls(productIds);
        Map<Long, RatingSummaryDto> ratings = productQueryRepository.findRatingSummaries(productIds);
        Set<Long> wishedIds = findWishedProductIds(loginMemberId, productIds);
        Map<Long, List<String>> tagNames = findTagNames(productIds);

        return product -> ProductListDto.from(product,
                mainImageUrls.get(product.getProductId()),
                ratings.getOrDefault(product.getProductId(), RatingSummaryDto.EMPTY),
                wishedIds.contains(product.getProductId()),
                tagNames.getOrDefault(product.getProductId(), List.of()));
    }

    // 상품들의 사용 중인 태그 이름을 쿼리 한 번으로 모아 상품 번호 → 태그 이름 목록으로 정리 (순서는 쿼리 순서 그대로)
    private Map<Long, List<String>> findTagNames(List<Long> productIds) {
        Map<Long, List<String>> names = new HashMap<>();
        if (productIds.isEmpty()) {
            return names;
        }
        for (ProductTagName row : productTagRepository.findEnabledTagNames(productIds)) {
            names.computeIfAbsent(row.getProductId(), id -> new ArrayList<>()).add(row.getTagName());
        }
        return names;
    }

    // 비로그인이거나 상품이 없으면 조회하지 않는다
    private Set<Long> findWishedProductIds(Long loginMemberId, List<Long> productIds) {
        if (loginMemberId == null || productIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(wishlistRepository.findWishedProductIds(loginMemberId, productIds));
    }

    // 입력값 정리와 범위 확인
    private void validate(ProductSearchCondition condition) {
        condition.setKeyword(trimToNull(condition.getKeyword()));
        condition.setColor(cleanList(condition.getColor(), this::trimToNull));
        condition.setBrandId(cleanList(condition.getBrandId(), Function.identity()));
        condition.setSizeId(cleanList(condition.getSizeId(), Function.identity()));
        condition.setMaterialId(cleanList(condition.getMaterialId(), Function.identity()));
        if (condition.getColor() != null && !condition.getColor().stream().allMatch(ProductColor::isValid)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "color", "정해진 색상이 아닙니다.");
        }

        checkRange("minPrice", "maxPrice", condition.getMinPrice(), condition.getMaxPrice());
        checkRange("minWidth", "maxWidth", toLong(condition.getMinWidth()), toLong(condition.getMaxWidth()));
        checkRange("minDepth", "maxDepth", toLong(condition.getMinDepth()), toLong(condition.getMaxDepth()));
        checkRange("minHeight", "maxHeight", toLong(condition.getMinHeight()), toLong(condition.getMaxHeight()));
    }

    // 여러 개 고르는 조건 정리: 빈 값과 중복을 빼고, 남은 게 없으면 조건 없음(null)
    private <T> List<T> cleanList(List<T> values, Function<T, T> cleaner) {
        if (values == null) {
            return null;
        }
        List<T> cleaned = values.stream().filter(Objects::nonNull).map(cleaner).filter(Objects::nonNull).distinct().toList();
        return cleaned.isEmpty() ? null : cleaned;
    }

    // 최솟값·최댓값은 0 이상이고, 둘 다 있으면 최솟값 <= 최댓값
    private void checkRange(String minField, String maxField, Long min, Long max) {
        if (min != null && min < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, minField, "0 이상이어야 합니다.");
        }
        if (max != null && max < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, maxField, "0 이상이어야 합니다.");
        }
        if (min != null && max != null && min > max) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, minField, maxField + "보다 클 수 없습니다.");
        }
    }

    // 선택한 카테고리 + 바로 아래 하위 카테고리 번호 (카테고리 조건이 없으면 null). 필터 선택지에서도 사용
    public List<Long> findCategoryIds(Long categoryId) {
        if (categoryId == null) {
            return null;
        }
        List<Long> ids = new ArrayList<>();
        ids.add(categoryId);
        for (CategoryEntity child : categoryRepository.findByParentCategoryId(categoryId)) {
            ids.add(child.getCategoryId());
        }
        return ids;
    }

    // 상품들의 대표 이미지를 한 번에 조회해서 상품 번호 → 이미지 주소로 정리 (장바구니에서도 사용)
    public Map<Long, String> findMainImageUrls(List<Long> productIds) {
        Map<Long, String> urls = new HashMap<>();
        if (productIds.isEmpty()) {
            return urls;
        }

        List<ProductImageEntity> images = productImageRepository
                .findByProductIdInAndImageTypeOrderBySortOrderAsc(productIds, ProductImageType.MAIN);
        for (ProductImageEntity image : images) {
            // sortOrder 순으로 왔으므로 상품마다 첫 번째 이미지만 사용
            urls.putIfAbsent(image.getProductId(), imageBaseUrl + image.getImagePath());
        }
        return urls;
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private Long toLong(Integer value) {
        return value == null ? null : value.longValue();
    }
}
