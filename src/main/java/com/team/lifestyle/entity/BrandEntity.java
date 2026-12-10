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
@Table(name = "tblBrand")
public class BrandEntity {

    @Id
    @SequenceGenerator(name = "seqBrand", sequenceName = "seqBrand", allocationSize = 1)
    @GeneratedValue(generator = "seqBrand", strategy = GenerationType.SEQUENCE)
    private Long brandId;

    private String brandName;
}
