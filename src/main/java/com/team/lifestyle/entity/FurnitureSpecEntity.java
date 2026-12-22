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
@Table(name = "tblFurnitureSpec")
public class FurnitureSpecEntity {

    @Id
    @SequenceGenerator(name = "seqFurnitureSpec", sequenceName = "seqFurnitureSpec", allocationSize = 1)
    @GeneratedValue(generator = "seqFurnitureSpec", strategy = GenerationType.SEQUENCE)
    private Long furnitureSpecId;

    private Long productOptionId;
    private BigDecimal widthMm;
    private BigDecimal depthMm;
    private BigDecimal heightMm;

    // 관리자 상품 등록 (명세 F-ADM-03)
    public static FurnitureSpecEntity create(Long productOptionId, BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {
        FurnitureSpecEntity entity = new FurnitureSpecEntity();
        entity.productOptionId = productOptionId;
        entity.widthMm = widthMm;
        entity.depthMm = depthMm;
        entity.heightMm = heightMm;
        return entity;
    }

    // 관리자 상품 수정 (명세 F-ADM-05)
    public void change(BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {
        this.widthMm = widthMm;
        this.depthMm = depthMm;
        this.heightMm = heightMm;
    }
}
