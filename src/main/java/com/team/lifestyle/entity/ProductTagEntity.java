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
@Table(name = "tblProductTag")
public class ProductTagEntity {

    @Id
    @SequenceGenerator(name = "seqProductTag", sequenceName = "seqProductTag", allocationSize = 1)
    @GeneratedValue(generator = "seqProductTag", strategy = GenerationType.SEQUENCE)
    private Long productTagId;

    private Long productId;
    private Long tagId;

    // 관리자 상품 등록 (명세 F-ADM-03)
    public static ProductTagEntity create(Long productId, Long tagId) {
        ProductTagEntity entity = new ProductTagEntity();
        entity.productId = productId;
        entity.tagId = tagId;
        return entity;
    }
}
