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
@Table(name = "tblMaterial")
public class MaterialEntity {

    @Id
    @SequenceGenerator(name = "seqMaterial", sequenceName = "seqMaterial", allocationSize = 1)
    @GeneratedValue(generator = "seqMaterial", strategy = GenerationType.SEQUENCE)
    private Long materialId;

    private Long categoryId;
    private String materialName;
}
