package com.team.lifestyle.entity;

import java.time.LocalDateTime;

import com.team.lifestyle.enums.ProductSaleStatus;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblProduct")
public class ProductEntity {

    @Id
    @SequenceGenerator(name = "seqProduct", sequenceName = "seqProduct", allocationSize = 1)
    @GeneratedValue(generator = "seqProduct", strategy = GenerationType.SEQUENCE)
    private Long productId;

    private Long categoryId;

    // 브랜드 (없을 수 있음). 필요할 때만 조회하도록 LAZY
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brandId")
    private BrandEntity brand;

    private String productName;
    private String description;
    private Long basePrice;

    @Enumerated(EnumType.STRING)
    private ProductSaleStatus saleStatus;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // 관리자 판매 상태 변경·삭제 (명세 F-ADM-06)
    public void changeSaleStatus(ProductSaleStatus saleStatus, LocalDateTime now) {
        this.saleStatus = saleStatus;
        this.updatedAt = now;
    }

    // 관리자 상품 등록 (명세 F-ADM-03)
    public static ProductEntity create(Long categoryId, BrandEntity brand, String productName, String description,
            long basePrice, ProductSaleStatus saleStatus, LocalDateTime now) {
        ProductEntity entity = new ProductEntity();
        entity.categoryId = categoryId;
        entity.brand = brand;
        entity.productName = productName;
        entity.description = description;
        entity.basePrice = basePrice;
        entity.saleStatus = saleStatus;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    // 관리자 상품 수정 (명세 F-ADM-05). 판매 상태는 changeSaleStatus로 따로 바꾼다
    public void edit(Long categoryId, BrandEntity brand, String productName, String description, long basePrice,
            LocalDateTime now) {
        this.categoryId = categoryId;
        this.brand = brand;
        this.productName = productName;
        this.description = description;
        this.basePrice = basePrice;
        this.updatedAt = now;
    }
}
