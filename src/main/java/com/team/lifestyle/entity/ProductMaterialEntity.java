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
}
