package com.team.lifestyle.dto;

import com.team.lifestyle.enums.ProductSaleStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

@Getter
@RequiredArgsConstructor
public class FittingProductDto {
    private final Long productId;
    private final String brandName;
    private final String productName;
    private final Long basePrice;
    private final String categoryType;
    private final String categoryName;
    private final String saleStatus;
    @Setter
    private String mainImageUrl;
}
