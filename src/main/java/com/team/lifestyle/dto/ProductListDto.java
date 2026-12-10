package com.team.lifestyle.dto;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.enums.ProductSaleStatus;

import lombok.Getter;

@Getter
public class ProductListDto {

    private final Long productId;
    private final Long categoryId;
    private final String brandName;
    private final String productName;
    private final Long basePrice;
    private final String mainImageUrl;
    private final double averageRating;
    private final long reviewCount;
    private final boolean soldOut;
    // 로그인한 회원이 찜한 상품인지 (카드의 하트 표시용, 비로그인이면 false)
    private final boolean wished;

    private ProductListDto(Long productId, Long categoryId, String brandName, String productName,
            Long basePrice, String mainImageUrl, double averageRating, long reviewCount, boolean soldOut,
            boolean wished) {
        this.productId = productId;
        this.categoryId = categoryId;
        this.brandName = brandName;
        this.productName = productName;
        this.basePrice = basePrice;
        this.mainImageUrl = mainImageUrl;
        this.averageRating = averageRating;
        this.reviewCount = reviewCount;
        this.soldOut = soldOut;
        this.wished = wished;
    }

    // mainImageUrl·rating·wished는 Service가 다른 테이블에서 한 번에 찾아 넘겨준다 (이미지가 없으면 null)
    public static ProductListDto from(ProductEntity entity, String mainImageUrl, RatingSummaryDto rating,
            boolean wished) {
        String brandName = entity.getBrand() == null ? null : entity.getBrand().getBrandName();

        return new ProductListDto(
                entity.getProductId(),
                entity.getCategoryId(),
                brandName,
                entity.getProductName(),
                entity.getBasePrice(),
                mainImageUrl,
                rating.averageRating(),
                rating.reviewCount(),
                entity.getSaleStatus() == ProductSaleStatus.SOLD_OUT,
                wished);
    }
}
