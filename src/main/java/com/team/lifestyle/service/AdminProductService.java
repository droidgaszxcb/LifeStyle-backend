package com.team.lifestyle.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AdminProductOptionDto;
import com.team.lifestyle.dto.AdminProductStatusDto;
import com.team.lifestyle.dto.AdminProductStatusRequest;
import com.team.lifestyle.dto.AdminProductSummaryDto;
import com.team.lifestyle.dto.AdminStockDto;
import com.team.lifestyle.dto.AdminStockRequest;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ProductSearchCondition;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.SizeEntity;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductOptionRepository.StockSummary;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.SizeRepository;

import lombok.RequiredArgsConstructor;

// 관리자 상품 목록(F-ADM-02)·판매 상태 변경과 삭제(F-ADM-06)·재고 관리(F-ADM-07)
@Service
@RequiredArgsConstructor
public class AdminProductService {

    // 한 번에 넣을 수 있는 최대 재고 (0을 하나 더 치는 실수 방지용)
    static final int MAX_STOCK = 1_000_000;

    private final ProductQueryRepository productQueryRepository;
    private final ProductRepository productRepository;
    private final ProductOptionRepository productOptionRepository;
    private final ProductColorRepository productColorRepository;
    private final SizeRepository sizeRepository;
    private final CategoryRepository categoryRepository;
    private final ProductService productService;
    private final VectorSyncMarker vectorSyncMarker;

    // ── 상품 목록 ──

    // saleStatus가 없으면 판매 중지·삭제 상품까지 모두. 정렬은 최근 등록순 (검색어가 있으면 카테고리 이름이 같은 상품 먼저)
    @Transactional(readOnly = true)
    public PageResponseDto<AdminProductSummaryDto> getProducts(String saleStatus, Long categoryId, String keyword,
            int page, int size) {
        List<ProductSaleStatus> statuses = saleStatus == null || saleStatus.isBlank()
                ? Arrays.asList(ProductSaleStatus.values())
                : List.of(parseSaleStatus(saleStatus));
        PageRequest pageRequest = PageResponseDto.toPageRequest(page, size, Sort.unsorted());

        // 쇼핑몰 상품 검색(키워드: 상품명·브랜드·태그·카테고리)을 그대로 쓰고 판매 상태만 넓힌다
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setKeyword(keyword == null || keyword.isBlank() ? null : keyword.trim());
        condition.setSort("latest");
        Page<ProductEntity> result = productQueryRepository.search(condition,
                productService.findCategoryIds(categoryId), statuses, pageRequest);

        List<Long> productIds = result.getContent().stream().map(ProductEntity::getProductId).toList();
        Map<Long, String> images = productService.findMainImageUrls(productIds);
        Map<Long, StockSummary> stocks = productIds.isEmpty() ? Map.of()
                : productOptionRepository.summarizeStock(productIds, ProductOptionStatus.SOLD_OUT).stream()
                        .collect(Collectors.toMap(StockSummary::getProductId, Function.identity()));
        Map<Long, CategoryEntity> categories = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(CategoryEntity::getCategoryId, Function.identity()));

        return PageResponseDto.from(result, product -> {
            CategoryEntity category = categories.get(product.getCategoryId());
            CategoryEntity group = category == null || category.getParentCategoryId() == null ? category
                    : categories.get(category.getParentCategoryId());
            StockSummary stock = stocks.get(product.getProductId());
            return new AdminProductSummaryDto(
                    product.getProductId(),
                    product.getProductName(),
                    product.getBrand() == null ? null : product.getBrand().getBrandName(),
                    product.getCategoryId(),
                    category == null ? null : category.getCategoryName(),
                    group == null ? null : group.getCategoryName(),
                    product.getBasePrice(),
                    product.getSaleStatus(),
                    images.get(product.getProductId()),
                    stock == null ? 0 : stock.getTotalStock(),
                    stock == null ? 0 : stock.getOptionCount(),
                    stock == null ? 0 : stock.getSoldOutCount(),
                    product.getCreatedAt(),
                    product.getUpdatedAt());
        });
    }

    // ── 옵션별 재고 조회 ──

    // 삭제된 옵션(enabled='N')만 빼고 판매중지·품절 옵션까지 모두. 삭제된 상품도 조회는 된다
    @Transactional(readOnly = true)
    public List<AdminProductOptionDto> getOptions(Long productId) {
        ProductEntity product = productRepository.findById(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        List<ProductOptionEntity> options =
                productOptionRepository.findByProductIdAndEnabledOrderByProductOptionIdAsc(productId, "Y");

        Map<Long, String> colorNames = productColorRepository.findByProductIdOrderByProductColorIdAsc(productId).stream()
                .collect(Collectors.toMap(ProductColorEntity::getProductColorId, ProductColorEntity::getColorName));
        List<Long> sizeIds = options.stream().map(ProductOptionEntity::getSizeId).filter(Objects::nonNull).distinct().toList();
        // 가구는 사이즈가 없어 get(null)을 하게 된다. Map.of()는 null 조회에서 예외가 나므로 쓰지 않는다
        Map<Long, String> sizeNames = sizeRepository.findAllById(sizeIds).stream()
                .collect(Collectors.toMap(SizeEntity::getSizeId, SizeEntity::getSizeName));

        return options.stream()
                .map(o -> new AdminProductOptionDto(
                        o.getProductOptionId(),
                        o.getOptionName(),
                        o.getProductColorId(),
                        colorNames.get(o.getProductColorId()),
                        o.getSizeId(),
                        sizeNames.get(o.getSizeId()),
                        o.getPriceAdjustment(),
                        product.getBasePrice() + (o.getPriceAdjustment() == null ? 0 : o.getPriceAdjustment()),
                        o.getStock(),
                        o.getOptionStatus()))
                .toList();
    }

    // ── 재고 수정 ──

    // 1) 옵션 행을 잠그고 읽는다 → 그사이 결제가 재고를 빼려 해도 이 작업이 끝날 때까지 기다린다
    // 2) expectedStock을 보냈는데 지금 재고와 다르면 409 (화면을 본 뒤 주문이 들어온 경우, 덮어쓰지 않는다)
    // 3) 옵션: 0이면 품절, 품절에서 채우면 판매중 (판매중지는 그대로)
    // 4) 상품: 이 옵션이 "살 수 있음 → 없음"이 되면, 살 수 있는 옵션이 하나도 안 남았을 때 상품도 품절
    //          "없음 → 있음"이 되면(재입고), 품절 상품을 판매중으로. 판매중지·삭제 상품은 그대로
    @Transactional
    public AdminStockDto changeStock(Long optionId, AdminStockRequest request) {
        int newStock = validStock(request == null ? null : request.stock());

        ProductOptionEntity option = productOptionRepository.findForUpdate(optionId)
                .filter(ProductOptionEntity::isEnabled)
                .orElseThrow(() -> new BusinessException(ErrorCode.OPTION_NOT_FOUND));
        if (request.expectedStock() != null && !request.expectedStock().equals(option.getStock())) {
            throw new BusinessException(ErrorCode.STOCK_CHANGED, "stock",
                    "지금 재고는 " + option.getStock() + "개입니다. 새로고침 후 다시 입력해 주세요.");
        }

        Long productId = option.getProductId();
        boolean wasPurchasable = option.isPurchasable();
        option.changeStock(newStock);
        boolean nowPurchasable = option.isPurchasable();
        Integer stock = option.getStock();
        ProductOptionStatus optionStatus = option.getOptionStatus();

        LocalDateTime now = LocalDateTime.now();
        if (!wasPurchasable && nowPurchasable) {
            productRepository.lockAll(List.of(productId));
            productRepository.reopenSoldOut(List.of(productId), ProductSaleStatus.SOLD_OUT, ProductSaleStatus.ON_SALE,
                    ProductOptionStatus.ON_SALE, now);
        } else if (wasPurchasable && !nowPurchasable) {
            productRepository.lockAll(List.of(productId));
            productRepository.closeSoldOut(List.of(productId), ProductSaleStatus.ON_SALE, ProductSaleStatus.SOLD_OUT,
                    ProductOptionStatus.ON_SALE, now);
        }
        // 위 UPDATE는 실행 전에 옵션 변경을 DB에 반영(flush)하고, 실행 후 영속성 컨텍스트를 비운다 → 상품은 새로 읽는다
        ProductSaleStatus productStatus = productRepository.findById(productId)
                .map(ProductEntity::getSaleStatus)
                .orElse(null);
        return new AdminStockDto(optionId, productId, stock, optionStatus, productStatus);
    }

    // ── 판매 상태 변경·삭제 ──

    // ON_SALE로 열었는데 살 수 있는 옵션이 없으면 SOLD_OUT이 된다 (응답의 saleStatus로 알 수 있다)
    // SOLD_OUT은 재입고·주문 취소로 자동으로 풀린다. 계속 막아 두려면 STOPPED (명세 F-ADM-06)
    @Transactional
    public AdminProductStatusDto changeStatus(Long productId, AdminProductStatusRequest request) {
        ProductSaleStatus target = parseTargetStatus(request == null ? null : request.saleStatus());

        // 잠그는 순서는 항상 옵션 → 상품 (결제·재고 수정과 같은 순서)
        if (target == ProductSaleStatus.ON_SALE
                && productOptionRepository.findAllForUpdate(productId).stream().noneMatch(ProductOptionEntity::isPurchasable)) {
            target = ProductSaleStatus.SOLD_OUT;
        }
        ProductEntity product = findForUpdate(productId);
        ProductSaleStatus before = product.getSaleStatus();
        if (before == target) {
            return new AdminProductStatusDto(productId, target); // 이미 그 상태면 아무것도 바꾸지 않는다
        }

        LocalDateTime now = LocalDateTime.now();
        product.changeSaleStatus(target, now);
        // 품절 상품은 벡터를 그대로 둔다 (AI 추천이 DB의 판매 상태를 다시 확인해서 뺀다)
        if (target == ProductSaleStatus.STOPPED) {
            vectorSyncMarker.markRemoved(productId, now);
        } else if (before == ProductSaleStatus.STOPPED) {
            vectorSyncMarker.markRestored(productId, now);
        }
        return new AdminProductStatusDto(productId, target);
    }

    // 소프트 삭제: 행은 남기고 판매 상태만 DELETED로 (주문·리뷰 기록 보존). 되돌리는 기능은 없다
    @Transactional
    public void delete(Long productId) {
        ProductEntity product = findForUpdate(productId);
        LocalDateTime now = LocalDateTime.now();
        product.changeSaleStatus(ProductSaleStatus.DELETED, now);
        vectorSyncMarker.markRemoved(productId, now);
    }

    // 없거나 이미 삭제된 상품이면 404
    private ProductEntity findForUpdate(Long productId) {
        return productRepository.findForUpdate(productId)
                .filter(product -> product.getSaleStatus() != ProductSaleStatus.DELETED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
    }

    private ProductSaleStatus parseTargetStatus(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "saleStatus", "바꿀 판매 상태를 보내 주세요.");
        }
        ProductSaleStatus target = parseSaleStatus(value);
        if (target == ProductSaleStatus.DELETED) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "saleStatus", "삭제는 상품 삭제로만 할 수 있습니다.");
        }
        return target;
    }

    // 0 이상 정수만. 1.5·-1·빈 값은 400
    private int validStock(BigDecimal stock) {
        if (stock == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "stock", "재고를 입력해 주세요.");
        }
        if (stock.signum() < 0 || stock.stripTrailingZeros().scale() > 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "stock", "재고는 0 이상의 정수만 입력할 수 있습니다.");
        }
        if (stock.compareTo(BigDecimal.valueOf(MAX_STOCK)) > 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "stock", "재고는 " + String.format("%,d", MAX_STOCK) + "개까지 입력할 수 있습니다.");
        }
        return stock.intValueExact();
    }

    private ProductSaleStatus parseSaleStatus(String value) {
        try {
            return ProductSaleStatus.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "saleStatus", "ON_SALE, SOLD_OUT, STOPPED, DELETED 중 하나여야 합니다.");
        }
    }
}
