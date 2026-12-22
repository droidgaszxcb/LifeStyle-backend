package com.team.lifestyle.dto;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.ProductSaleStatus;

// GET /api/admin/products 한 줄
//   productGroup = 상품군(의류·가구), categoryName = 하위 카테고리(티셔츠·소파 등)
//   totalStock·optionCount·soldOutOptionCount = 삭제된 옵션은 빼고 센다
public record AdminProductSummaryDto(
        Long productId,
        String productName,
        String brandName,
        Long categoryId,
        String categoryName,
        String productGroup,
        Long basePrice,
        ProductSaleStatus saleStatus,
        String mainImageUrl,
        long totalStock,
        long optionCount,
        long soldOutOptionCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
