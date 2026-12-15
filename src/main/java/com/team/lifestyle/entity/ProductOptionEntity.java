package com.team.lifestyle.entity;

import com.team.lifestyle.enums.ProductOptionStatus;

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
@Table(name = "tblProductOption")
public class ProductOptionEntity {

    @Id
    @SequenceGenerator(name = "seqProductOption", sequenceName = "seqProductOption", allocationSize = 1)
    @GeneratedValue(generator = "seqProductOption", strategy = GenerationType.SEQUENCE)
    private Long productOptionId;

    private Long productId;
    private Long productColorId;
    private Long sizeId;
    private String optionName;
    private Long priceAdjustment;
    private Integer stock;

    @Enumerated(EnumType.STRING)
    private ProductOptionStatus optionStatus;

    // 'Y' = 사용, 'N' = 삭제된 옵션 (주문·장바구니 기록 보존용 소프트 삭제)
    private String enabled;

    public boolean isEnabled() {
        return "Y".equals(enabled);
    }

    // 지금 살 수 있는 옵션인지 (판매중 + 재고 있음). 상품 판매 상태는 따로 본다
    public boolean isPurchasable() {
        return optionStatus == ProductOptionStatus.ON_SALE && stock != null && stock > 0;
    }

    // 관리자 재고 수정 (명세 F-ADM-07): 0이 되면 품절, 품절에서 다시 채우면 판매중. 판매중지(STOPPED)는 그대로
    public void changeStock(int newStock) {
        this.stock = newStock;
        if (newStock == 0 && optionStatus == ProductOptionStatus.ON_SALE) {
            this.optionStatus = ProductOptionStatus.SOLD_OUT;
        } else if (newStock > 0 && optionStatus == ProductOptionStatus.SOLD_OUT) {
            this.optionStatus = ProductOptionStatus.ON_SALE;
        }
    }

    // 관리자 상품 등록 (명세 F-ADM-03)·수정 때 새 옵션. wanted = 관리자가 고른 상태 (null이면 판매)
    public static ProductOptionEntity create(Long productId, Long productColorId, Long sizeId, String optionName,
            long priceAdjustment, int stock, ProductOptionStatus wanted) {
        ProductOptionEntity entity = new ProductOptionEntity();
        entity.productId = productId;
        entity.productColorId = productColorId;
        entity.sizeId = sizeId;
        entity.optionName = optionName;
        entity.priceAdjustment = priceAdjustment;
        entity.stock = stock;
        entity.optionStatus = statusFor(wanted, stock);
        entity.enabled = "Y";
        return entity;
    }

    // 관리자 상품 수정 (명세 F-ADM-05): 이미 있는 옵션 고치기. 지웠던 옵션을 같은 이름으로 다시 쓰면 되살린다
    public void edit(Long productColorId, Long sizeId, String optionName, long priceAdjustment, int stock,
            ProductOptionStatus wanted) {
        this.productColorId = productColorId;
        this.sizeId = sizeId;
        this.optionName = optionName;
        this.priceAdjustment = priceAdjustment;
        this.stock = stock;
        this.optionStatus = statusFor(wanted, stock);
        this.enabled = "Y";
    }

    // 관리자 상품 수정에서 빠진 옵션: 실제로 지우지 않는다 (주문·장바구니 기록 보존)
    public void disable() {
        this.enabled = "N";
    }

    // 판매 중지를 고르면 중지, 아니면 재고가 있으면 판매·없으면 품절
    private static ProductOptionStatus statusFor(ProductOptionStatus wanted, int stock) {
        if (wanted == ProductOptionStatus.STOPPED) {
            return ProductOptionStatus.STOPPED;
        }
        return stock > 0 ? ProductOptionStatus.ON_SALE : ProductOptionStatus.SOLD_OUT;
    }

    // 관리자 상품 수정: 옵션 이름을 맞바꿀 때 잠깐 쓰는 임시 이름 (같은 트랜잭션 안에서 바로 진짜 이름으로 바뀐다)
    public void rename(String optionName) {
        this.optionName = optionName;
    }
}
