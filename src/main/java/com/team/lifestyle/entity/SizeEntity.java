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
@Table(name = "tblSize")
public class SizeEntity {

    @Id
    @SequenceGenerator(name = "seqSize", sequenceName = "seqSize", allocationSize = 1)
    @GeneratedValue(generator = "seqSize", strategy = GenerationType.SEQUENCE)
    private Long sizeId;

    private String sizeName;
}
