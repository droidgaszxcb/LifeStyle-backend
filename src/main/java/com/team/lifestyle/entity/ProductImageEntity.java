package com.team.lifestyle.entity;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.ProductImageType;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "tblProductImage")
public class ProductImageEntity {

    @Id
    @SequenceGenerator(name = "seqProductImage", sequenceName = "seqProductImage", allocationSize = 1)
    @GeneratedValue(generator = "seqProductImage", strategy = GenerationType.SEQUENCE)
    private Long productImageId;

    private Long productId;
    private Long productOptionId;
    private Long productColorId;
    private String imagePath;

    @Enumerated(EnumType.STRING)
    private ProductImageType imageType;

    private Integer sortOrder;
    private LocalDateTime createdAt;

    public static ProductImageEntity create(Long productId, ProductImageType imageType, String imagePath,
            Long productColorId, Long productOptionId, int sortOrder) {
        ProductImageEntity image = new ProductImageEntity();
        image.productId = productId;
        image.imageType = imageType;
        image.imagePath = imagePath;
        image.productColorId = productColorId;
        image.productOptionId = productOptionId;
        image.sortOrder = sortOrder;
        image.createdAt = LocalDateTime.now();
        return image;
    }
}
