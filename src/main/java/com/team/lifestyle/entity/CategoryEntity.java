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
@Table(name = "tblCategory")
public class CategoryEntity {

    @Id
    @SequenceGenerator(name = "seqCategory", sequenceName = "seqCategory", allocationSize = 1)
    @GeneratedValue(generator = "seqCategory", strategy = GenerationType.SEQUENCE)
    private Long categoryId;
    
    private Long parentCategoryId;
    private String categoryName;
    private String categoryType;
    private Integer sortOrder;
    
}
