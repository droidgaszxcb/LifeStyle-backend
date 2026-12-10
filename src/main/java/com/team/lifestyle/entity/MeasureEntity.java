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
@Table(name = "tblMeasure")
public class MeasureEntity {

    @Id
    @SequenceGenerator(name = "seqMeasure", sequenceName = "seqMeasure", allocationSize = 1)
    @GeneratedValue(generator = "seqMeasure", strategy = GenerationType.SEQUENCE)
    private Long measureId;

    private Long productId;
    private Long sizeId;
    private String measureCode;
    private BigDecimal measureValue;
}
