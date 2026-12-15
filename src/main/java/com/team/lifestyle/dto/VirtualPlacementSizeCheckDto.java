package com.team.lifestyle.dto;

import java.math.BigDecimal;

import com.team.lifestyle.enums.SizeCheckResult;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class VirtualPlacementSizeCheckDto {
    private final SizeCheckResult result;
    // 가구 규격
    private final BigDecimal furnitureWidth;
    private final BigDecimal furnitureDepth;
    private final BigDecimal furnitureHeight;
    // 여유 = 공간 - 가구
    private final BigDecimal widthMargin;
    private final BigDecimal depthMargin;
    private final BigDecimal heightMargin;
}
