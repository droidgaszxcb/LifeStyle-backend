package com.team.lifestyle.entity;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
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
@Table(name = "tblProductMaterial")
public class ProductMaterialEntity {

    @Id
    @SequenceGenerator(name = "seqProductMaterial", sequenceName = "seqProductMaterial", allocationSize = 1)
    @GeneratedValue(generator = "seqProductMaterial", strategy = GenerationType.SEQUENCE)
    private Long productMaterialId;

    private Long materialId;
    private Long productId;
    private BigDecimal materialRatio;

    // 관리자 상품 등록 (명세 F-ADM-03)
    public static ProductMaterialEntity create(Long productId, Long materialId, BigDecimal materialRatio) {
        ProductMaterialEntity entity = new ProductMaterialEntity();
        entity.productId = productId;
        entity.materialId = materialId;
        entity.materialRatio = materialRatio;
        return entity;
    }

    // 관리자 상품 수정 (명세 F-ADM-05)
    public void changeRatio(BigDecimal materialRatio) {
        this.materialRatio = materialRatio;
    }
}
