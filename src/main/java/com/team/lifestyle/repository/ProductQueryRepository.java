package com.team.lifestyle.repository;

import static com.team.lifestyle.entity.QBrandEntity.brandEntity;
import static com.team.lifestyle.entity.QCategoryEntity.categoryEntity;
import static com.team.lifestyle.entity.QFurnitureSpecEntity.furnitureSpecEntity;
import static com.team.lifestyle.entity.QProductColorEntity.productColorEntity;
import static com.team.lifestyle.entity.QProductEntity.productEntity;
import static com.team.lifestyle.entity.QProductMaterialEntity.productMaterialEntity;
import static com.team.lifestyle.entity.QProductOptionEntity.productOptionEntity;
import static com.team.lifestyle.entity.QProductTagEntity.productTagEntity;
import static com.team.lifestyle.entity.QReviewEntity.reviewEntity;
import static com.team.lifestyle.entity.QTagEntity.tagEntity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.NumberPath;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.JPQLQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.team.lifestyle.dto.ProductSearchCondition;
import com.team.lifestyle.dto.RatingSummaryDto;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.QBrandEntity;
import com.team.lifestyle.entity.QCategoryEntity;
import com.team.lifestyle.entity.QOrderEntity;
import com.team.lifestyle.entity.QOrderItemEntity;
import com.team.lifestyle.entity.QReviewEntity;
import com.team.lifestyle.entity.QWishlistEntity;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.ProductSaleStatus;

import lombok.RequiredArgsConstructor;

// 상품 목록 검색 (조건이 들어온 것만 골라 붙이는 동적 쿼리)
@Repository
@RequiredArgsConstructor
public class ProductQueryRepository {

    private static final String ENABLED = "Y";

    // 검색어에서 쓰는 최대 단어 수 (단어마다 조건이 붙으므로, 아주 긴 검색어로 쿼리가 커지는 것을 막는다)
    private static final int MAX_KEYWORD_WORDS = 10;

    private final JPAQueryFactory factory;

    public Page<ProductEntity> search(ProductSearchCondition condition, List<Long> categoryIds,
            List<ProductSaleStatus> saleStatuses, Pageable pageable) {

        BooleanBuilder where = new BooleanBuilder();
        where.and(productEntity.saleStatus.in(saleStatuses));
        where.and(categoryIn(categoryIds));
        where.and(brandIn(condition.getBrandId()));
        where.and(priceBetween(condition.getMinPrice(), condition.getMaxPrice()));
        where.and(keywordMatches(condition.getKeyword()));
        where.and(hasColor(condition.getColor()));
        where.and(hasSize(condition.getSizeId()));
        where.and(hasMaterial(condition.getMaterialId()));
        where.and(furnitureSizeMatches(condition));

        // 1) 이번 페이지 상품 (브랜드는 fetchJoin으로 같은 SELECT에서 함께)
        List<ProductEntity> content = factory
                .selectFrom(productEntity)
                .leftJoin(productEntity.brand, brandEntity).fetchJoin()
                .where(where)
                .orderBy(orderBy(condition))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        // 2) 전체 개수 (페이지 수 계산용)
        Long total = factory
                .select(productEntity.count())
                .from(productEntity)
                .where(where)
                .fetchOne();

        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    // 상품 번호들로 상품을 브랜드와 함께 조회 (찜 목록 등). 순서는 보장하지 않는다
    public List<ProductEntity> findAllWithBrand(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        return factory
                .selectFrom(productEntity)
                .leftJoin(productEntity.brand, brandEntity).fetchJoin()
                .where(productEntity.productId.in(productIds))
                .fetch();
    }

    // 메인 페이지 신상품: 최근 등록순으로 limit개
    public List<ProductEntity> findNewProducts(List<ProductSaleStatus> saleStatuses, int limit) {
        return factory
                .selectFrom(productEntity)
                .leftJoin(productEntity.brand, brandEntity).fetchJoin()
                .where(productEntity.saleStatus.in(saleStatuses))
                .orderBy(productEntity.createdAt.desc(), productEntity.productId.desc())
                .limit(limit)
                .fetch();
    }

    // 메인 페이지 인기 상품: 찜 많은 순 → 평균 평점 높은 순 → 리뷰 많은 순 → 최신 번호 순으로 limit개
    // 찜 수·평점은 컬럼이 없어서 서브쿼리로 그때그때 센다 (명세 F-PRD-01)
    public List<ProductEntity> findPopularProducts(List<ProductSaleStatus> saleStatuses, int limit) {
        QWishlistEntity wish = new QWishlistEntity("popularWish");
        JPQLQuery<Long> wishCount = JPAExpressions
                .select(wish.count())
                .from(wish)
                .where(wish.productId.eq(productEntity.productId));

        OrderSpecifier<?>[] rating = ratingOrder();
        OrderSpecifier<?>[] order = new OrderSpecifier<?>[rating.length + 1];
        order[0] = new OrderSpecifier<>(Order.DESC, wishCount);
        System.arraycopy(rating, 0, order, 1, rating.length);

        return factory
                .selectFrom(productEntity)
                .leftJoin(productEntity.brand, brandEntity).fetchJoin()
                .where(productEntity.saleStatus.in(saleStatuses))
                .orderBy(order)
                .limit(limit)
                .fetch();
    }

    // ---- 조건 메서드: 값이 없으면 null을 돌려주고, BooleanBuilder는 null 조건을 무시한다 ----

    private BooleanExpression categoryIn(List<Long> categoryIds) {
        return categoryIds == null ? null : productEntity.categoryId.in(categoryIds);
    }

    private BooleanExpression brandIn(List<Long> brandIds) {
        return brandIds == null ? null : productEntity.brand.brandId.in(brandIds);
    }

    private BooleanBuilder priceBetween(Long minPrice, Long maxPrice) {
        BooleanBuilder builder = new BooleanBuilder();
        if (minPrice != null) {
            builder.and(productEntity.basePrice.goe(minPrice));
        }
        if (maxPrice != null) {
            builder.and(productEntity.basePrice.loe(maxPrice));
        }
        return builder;
    }

    // 검색어를 단어로 나눈다: 띄어쓰기와 #에서 자르고 중복은 뺀다 (예: "#가을 셔츠" → 가을, 셔츠)
    // 화면이 태그를 #가을로 보여 줘서 그대로 검색하는 경우가 있다. #만 넣으면 나눌 단어가 없으므로 그대로 찾는다
    static List<String> splitKeyword(String keyword) {
        List<String> words = Arrays.stream(keyword.split("(?U)[\\s#]+"))
                .filter(word -> !word.isEmpty())
                .distinct()
                .limit(MAX_KEYWORD_WORDS)
                .toList();
        return words.isEmpty() ? List.of(keyword) : words;
    }

    // 키워드: 단어가 여러 개면 모두 맞는 상품만 (예: "가을 셔츠" → 가을에도 맞고 셔츠에도 맞는 상품)
    private BooleanBuilder keywordMatches(String keyword) {
        BooleanBuilder builder = new BooleanBuilder();
        if (keyword == null) {
            return builder;
        }
        for (String word : splitKeyword(keyword)) {
            builder.and(wordMatches(word));
        }
        return builder;
    }

    // 단어 하나: 상품명 · 브랜드명 · 태그명 · 카테고리명(상품의 카테고리 또는 그 상위 카테고리) 중 하나에 들어 있으면 된다
    private BooleanBuilder wordMatches(String keyword) {
        BooleanBuilder builder = new BooleanBuilder();

        QCategoryEntity parent = new QCategoryEntity("parentCategory");
        QBrandEntity keywordBrand = new QBrandEntity("keywordBrand");

        builder.or(productEntity.productName.containsIgnoreCase(keyword));
        // 브랜드는 서브쿼리로 확인 (조인으로 하면 브랜드 없는 상품이 개수 쿼리에서 빠질 수 있음)
        builder.or(JPAExpressions.selectOne()
                .from(keywordBrand)
                .where(keywordBrand.brandId.eq(productEntity.brand.brandId),
                        keywordBrand.brandName.containsIgnoreCase(keyword))
                .exists());
        builder.or(JPAExpressions.selectOne()
                .from(productTagEntity, tagEntity)
                .where(productTagEntity.productId.eq(productEntity.productId),
                        productTagEntity.tagId.eq(tagEntity.tagId),
                        tagEntity.enabled.eq(ENABLED),
                        tagEntity.tagName.containsIgnoreCase(keyword))
                .exists());
        builder.or(JPAExpressions.selectOne()
                .from(categoryEntity)
                .where(categoryEntity.categoryId.eq(productEntity.categoryId),
                        categoryEntity.categoryName.containsIgnoreCase(keyword)
                                .or(categoryEntity.parentCategoryId.in(
                                        JPAExpressions.select(parent.categoryId)
                                                .from(parent)
                                                .where(parent.categoryName.containsIgnoreCase(keyword)))))
                .exists());
        return builder;
    }

    // 색상 이름에 기본색이 들어간 색상이 하나라도 있는 상품 (예: 블루 → 라이트 블루, 블루 스트라이프)
    // 사용 중인 옵션이 쓰는 색상만 (상세 화면과 같은 기준). 관리자가 뺀 색상도 지난 주문 때문에 행은 남아 있어서 걸러야 한다
    // 여러 개면 그중 하나라도 맞는 상품. colors는 ProductService가 정해진 기본색(ProductColor)인지 미리 확인한다
    private BooleanExpression hasColor(List<String> colors) {
        if (colors == null) {
            return null;
        }
        BooleanBuilder anyColor = new BooleanBuilder();
        colors.forEach(color -> anyColor.or(productColorEntity.colorName.contains(color)));
        return JPAExpressions.selectOne()
                .from(productColorEntity, productOptionEntity)
                .where(productColorEntity.productId.eq(productEntity.productId),
                        productOptionEntity.productColorId.eq(productColorEntity.productColorId),
                        productOptionEntity.enabled.eq(ENABLED),
                        anyColor)
                .exists();
    }

    private BooleanExpression hasSize(List<Long> sizeIds) {
        if (sizeIds == null) {
            return null;
        }
        return JPAExpressions.selectOne()
                .from(productOptionEntity)
                .where(productOptionEntity.productId.eq(productEntity.productId),
                        productOptionEntity.enabled.eq(ENABLED),
                        productOptionEntity.sizeId.in(sizeIds))
                .exists();
    }

    private BooleanExpression hasMaterial(List<Long> materialIds) {
        if (materialIds == null) {
            return null;
        }
        return JPAExpressions.selectOne()
                .from(productMaterialEntity)
                .where(productMaterialEntity.productId.eq(productEntity.productId),
                        productMaterialEntity.materialId.in(materialIds))
                .exists();
    }

    // 가구 치수: 가로·깊이·높이 조건을 모두 만족하는 옵션이 하나라도 있는 상품
    private BooleanExpression furnitureSizeMatches(ProductSearchCondition condition) {
        if (!condition.hasFurnitureSize()) {
            return null;
        }

        BooleanBuilder sizeWhere = new BooleanBuilder();
        sizeWhere.and(between(furnitureSpecEntity.widthMm, condition.getMinWidth(), condition.getMaxWidth()));
        sizeWhere.and(between(furnitureSpecEntity.depthMm, condition.getMinDepth(), condition.getMaxDepth()));
        sizeWhere.and(between(furnitureSpecEntity.heightMm, condition.getMinHeight(), condition.getMaxHeight()));

        return JPAExpressions.selectOne()
                .from(productOptionEntity, furnitureSpecEntity)
                .where(productOptionEntity.productId.eq(productEntity.productId),
                        productOptionEntity.enabled.eq(ENABLED),
                        furnitureSpecEntity.productOptionId.eq(productOptionEntity.productOptionId),
                        sizeWhere)
                .exists();
    }

    private BooleanBuilder between(NumberPath<BigDecimal> path, Integer min, Integer max) {
        BooleanBuilder builder = new BooleanBuilder();
        if (min != null) {
            builder.and(path.goe(BigDecimal.valueOf(min)));
        }
        if (max != null) {
            builder.and(path.loe(BigDecimal.valueOf(max)));
        }
        return builder;
    }

    // 목록에 보이는 상품이 하나라도 있는 브랜드 번호 (필터 선택지용). categoryIds가 null이면 전체
    public List<Long> findBrandIdsWithProducts(List<Long> categoryIds, List<ProductSaleStatus> saleStatuses) {
        return factory
                .select(productEntity.brand.brandId)
                .distinct()
                .from(productEntity)
                .where(productEntity.saleStatus.in(saleStatuses),
                        productEntity.brand.isNotNull(),
                        categoryIn(categoryIds))
                .fetch();
    }

    // 여러 상품의 평균 평점·리뷰 수를 한 번에 조회 (리뷰가 없는 상품은 결과에 없음)
    public Map<Long, RatingSummaryDto> findRatingSummaries(List<Long> productIds) {
        Map<Long, RatingSummaryDto> summaries = new HashMap<>();
        if (productIds.isEmpty()) {
            return summaries;
        }

        List<Tuple> rows = factory
                .select(reviewEntity.productId, reviewEntity.rating.avg(), reviewEntity.count())
                .from(reviewEntity)
                .where(reviewEntity.productId.in(productIds),
                        orderNotCanceled(reviewEntity, "summary"))
                .groupBy(reviewEntity.productId)
                .fetch();

        for (Tuple row : rows) {
            summaries.put(row.get(reviewEntity.productId),
                    RatingSummaryDto.of(row.get(reviewEntity.rating.avg()), row.get(reviewEntity.count())));
        }
        return summaries;
    }

    // 키워드가 있으면 "카테고리 이름이 키워드와 같은 상품"을 먼저, 그다음 고른 정렬 (명세 F-PRD-03~06)
    private OrderSpecifier<?>[] orderBy(ProductSearchCondition condition) {
        OrderSpecifier<?>[] sortOrder = orderBy(condition.getSort());
        if (condition.getKeyword() == null) {
            return sortOrder;
        }

        OrderSpecifier<?>[] result = new OrderSpecifier<?>[sortOrder.length + 1];
        result[0] = categoryMatchFirst(condition.getKeyword());
        System.arraycopy(sortOrder, 0, result, 1, sortOrder.length);
        return result;
    }

    // 상품의 카테고리(또는 그 상위 카테고리) 이름이 키워드 전체나 그중 한 단어와 같으면 0, 아니면 1 → 오름차순이면 일치한 상품이 먼저
    // 예: "셔츠"·"가을 셔츠" 검색 → 셔츠 카테고리 상품이 먼저, 이름에만 "셔츠"가 들어간 티셔츠·데님 셔츠 등은 그 뒤
    private OrderSpecifier<Integer> categoryMatchFirst(String keyword) {
        QCategoryEntity matched = new QCategoryEntity("matchedCategory");
        QCategoryEntity matchedParent = new QCategoryEntity("matchedParentCategory");
        List<String> names = new ArrayList<>(splitKeyword(keyword.toLowerCase()));
        names.add(keyword.toLowerCase()); // 띄어쓰기가 있는 카테고리 이름도 찾게 전체도 넣는다

        BooleanExpression categoryMatches = productEntity.categoryId.in(
                JPAExpressions.select(matched.categoryId)
                        .from(matched)
                        .where(matched.categoryName.lower().in(names)
                                .or(matched.parentCategoryId.in(
                                        JPAExpressions.select(matchedParent.categoryId)
                                                .from(matchedParent)
                                                .where(matchedParent.categoryName.lower().in(names))))));

        return new CaseBuilder()
                .when(categoryMatches).then(0)
                .otherwise(1)
                .asc();
    }

    // 정렬: 모르는 값은 최신순. 값이 같으면 번호 내림차순으로 순서 고정
    private OrderSpecifier<?>[] orderBy(String sort) {
        if ("rating".equals(sort)) {
            return ratingOrder();
        }
        OrderSpecifier<?> first = switch (sort) {
            case "priceAsc" -> productEntity.basePrice.asc();
            case "priceDesc" -> productEntity.basePrice.desc();
            default -> productEntity.createdAt.desc();
        };
        return new OrderSpecifier<?>[] { first, productEntity.productId.desc() };
    }

    // 평점순: 평균 평점 높은 순 → 리뷰 많은 순 → 최신 번호 순. 리뷰 없는 상품은 맨 뒤
    private OrderSpecifier<?>[] ratingOrder() {
        QReviewEntity avgReview = new QReviewEntity("avgReview");
        QReviewEntity countReview = new QReviewEntity("countReview");

        JPQLQuery<Double> averageRating = JPAExpressions
                .select(avgReview.rating.avg())
                .from(avgReview)
                .where(avgReview.productId.eq(productEntity.productId),
                        orderNotCanceled(avgReview, "avg"));
        JPQLQuery<Long> reviewCount = JPAExpressions
                .select(countReview.count())
                .from(countReview)
                .where(countReview.productId.eq(productEntity.productId),
                        orderNotCanceled(countReview, "count"));

        return new OrderSpecifier<?>[] {
                new OrderSpecifier<>(Order.DESC, averageRating, OrderSpecifier.NullHandling.NullsLast),
                new OrderSpecifier<>(Order.DESC, reviewCount),
                productEntity.productId.desc()
        };
    }

    // 리뷰의 주문이 취소되지 않았는지 (평점은 취소된 주문의 리뷰를 빼고 계산 - 명세 F-REV-05)
    // aliasPrefix: 한 쿼리 안에서 서브쿼리 별칭이 겹치지 않게 붙이는 이름
    static BooleanExpression orderNotCanceled(QReviewEntity review, String aliasPrefix) {
        QOrderItemEntity orderItem = new QOrderItemEntity(aliasPrefix + "OrderItem");
        QOrderEntity order = new QOrderEntity(aliasPrefix + "Order");

        return JPAExpressions.selectOne()
                .from(orderItem, order)
                .where(orderItem.orderItemId.eq(review.orderItemId),
                        order.orderId.eq(orderItem.orderId),
                        order.orderStatus.ne(OrderStatus.CANCELED))
                .exists();
    }
}
