package com.team.lifestyle.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class AiUsageDto {
    private Long aiUsageId;
    private Long memberId;
    private Long productOptionId;
    private String featureType;
    private String modelName;
    private String requestStatus;
    private String providerRequestId;
    private LocalDateTime requestedAt;
    private LocalDateTime finishedAt;
    private BigDecimal inputTokens;
    private BigDecimal outputTokens;
    private BigDecimal estimatedCost;
    private String costCurrency;
    private String errorCode;
    private String requestKey;
    private String entryType;
    private Integer attemptNo;
    private Short quotaCount;
    private String errorMessage;
}
