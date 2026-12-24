package com.team.lifestyle.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "tblAiUsage", 
		uniqueConstraints = @UniqueConstraint(name = "UQ16_1", columnNames = {"requestKey", "entryType", "attemptNo"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiUsageEntity {

    @Id
    @SequenceGenerator(name = "seqAiUsage", sequenceName = "seqAiUsage", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seqAiUsage")
    private Long aiUsageId;
    private Long memberId;
    private Long productOptionId;
    @Column(nullable = false, length = 30)
    private String featureType;
    @Column(length = 100)
    private String modelName;
    @Column(nullable = false, length = 20)
    private String requestStatus;
    @Column(length = 255)
    private String providerRequestId;
    @Column(nullable = false)
    private LocalDateTime requestedAt;
    private LocalDateTime finishedAt;
    @Column(precision = 12, scale = 0)
    private BigDecimal inputTokens;
    @Column(precision = 12, scale = 0)
    private BigDecimal outputTokens;
    @Column(precision = 16, scale = 8)
    private BigDecimal estimatedCost;
    @Column(length = 3)
    private String costCurrency;
    @Column(length = 100)
    private String errorCode;
    @Column(nullable = false, length = 100)
    private String requestKey;
    @Column(nullable = false, length = 12)
    private String entryType;
    @Column(nullable = false)
    private Integer attemptNo;
    @Column(nullable = false)
    private Short quotaCount;
    @Column(length = 500)
    private String errorMessage;
}
