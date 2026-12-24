package com.team.lifestyle.dto;

import java.math.BigDecimal;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VirtualPlacementSizeCheckRequest {
    private Long optionId;
    private BigDecimal spaceWidth;    // 가로
    private BigDecimal spaceDepth;    // 깊이
    private BigDecimal spaceHeight;   // 높이
}
