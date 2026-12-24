package com.team.lifestyle.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public class VirtualPlacementOptionDto {
    private final Long productId;
    private final String brandName;
    private final String productName;
    private final String categoryName;			// 소파, 테이블 등
    private final Long optionId;
    private final String optionName;			// 크림 베이지 등
    private final Long price;					// 기본가 + 옵션 추가금
    private final BigDecimal widthMm;
    private final BigDecimal depthMm;
    private final BigDecimal heightMm;
    private final Boolean soldOut;
    private final String placementImageUrl;
    private final String modelUrl;				// 가구 glb 경로
}
