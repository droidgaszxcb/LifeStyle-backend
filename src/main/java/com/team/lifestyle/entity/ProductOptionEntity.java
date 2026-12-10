package com.team.lifestyle.entity;

import com.team.lifestyle.enums.ProductOptionStatus;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblProductOption")
public class ProductOptionEntity {

    @Id
    @SequenceGenerator(name = "seqProductOption", sequenceName = "seqProductOption", allocationSize = 1)
    @GeneratedValue(generator = "seqProductOption", strategy = GenerationType.SEQUENCE)
    private Long productOptionId;

    private Long productId;
    private Long productColorId;
    private Long sizeId;
    private String optionName;
    private Long priceAdjustment;
    private Integer stock;

    @Enumerated(EnumType.STRING)
    private ProductOptionStatus optionStatus;

    // 'Y' = 사용, 'N' = 삭제된 옵션 (주문·장바구니 기록 보존용 소프트 삭제)
    private String enabled;
}
