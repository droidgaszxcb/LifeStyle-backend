package com.team.lifestyle.entity;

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
@Table(name = "tblProductColor")
public class ProductColorEntity {

    @Id
    @SequenceGenerator(name = "seqProductColor", sequenceName = "seqProductColor", allocationSize = 1)
    @GeneratedValue(generator = "seqProductColor", strategy = GenerationType.SEQUENCE)
    private Long productColorId;

    private Long productId;
    private String colorName;

    // 관리자 상품 등록 (명세 F-ADM-03)
    public static ProductColorEntity create(Long productId, String colorName) {
        ProductColorEntity entity = new ProductColorEntity();
        entity.productId = productId;
        entity.colorName = colorName;
        return entity;
    }
}
