package com.team.lifestyle.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;

import jakarta.persistence.LockModeType;

// 상품 목록 검색(필터)은 ProductQueryRepository(QueryDSL)에서 한다
public interface ProductRepository extends JpaRepository<ProductEntity, Long> {

    // 관리자 상품 이미지·판매 상태·삭제: 상품 행을 잠그고 읽는다. 같은 상품의 작업이 동시에 와도 한 번에 하나씩 처리된다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProductEntity p where p.productId = :productId")
    Optional<ProductEntity> findForUpdate(@Param("productId") Long productId);

    // 재고가 바뀐 뒤 상품의 품절 여부를 정하기 전에 잠근다 (결제·주문 취소·재고 수정). 그다음 closeSoldOut / reopenSoldOut을 부른다
    // 안 잠그면: 마지막 옵션 두 개를 두 주문이 동시에 살 때, 서로 상대의 재고가 아직 남은 줄 알고 둘 다 품절로 안 바꾼다
    // 상품 번호 순서로 잠근다 (여러 상품을 사는 주문끼리 서로 기다리다 멈추지 않게)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProductEntity p where p.productId in :productIds order by p.productId")
    List<ProductEntity> lockAll(@Param("productIds") Collection<Long> productIds);

    // 주문 취소·재입고: 품절(SOLD_OUT)이었던 상품을 다시 판매중(ON_SALE)으로. 판매중지·삭제 상품은 건드리지 않는다
    // 살 수 있는 옵션(사용 중 + 판매중 + 재고 > 0)이 있을 때만 (판매 중지한 옵션의 주문을 취소해도 상품은 품절 그대로)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ProductEntity p set p.saleStatus = :onSale, p.updatedAt = :now "
            + "where p.productId in :productIds and p.saleStatus = :soldOut "
            + "and exists (select o.productOptionId from ProductOptionEntity o where o.productId = p.productId "
            + "and o.enabled = 'Y' and o.optionStatus = :optionOnSale and o.stock > 0)")
    int reopenSoldOut(@Param("productIds") Collection<Long> productIds, @Param("soldOut") ProductSaleStatus soldOut,
            @Param("onSale") ProductSaleStatus onSale, @Param("optionOnSale") ProductOptionStatus optionOnSale,
            @Param("now") LocalDateTime now);

    // 결제하기: 살 수 있는 옵션(사용 중 + 판매중 + 재고 > 0)이 하나도 안 남은 상품을 품절(SOLD_OUT)로 (명세 F-ORD-03)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ProductEntity p set p.saleStatus = :soldOut, p.updatedAt = :now "
            + "where p.productId in :productIds and p.saleStatus = :onSale "
            + "and not exists (select o.productOptionId from ProductOptionEntity o where o.productId = p.productId "
            + "and o.enabled = 'Y' and o.optionStatus = :optionOnSale and o.stock > 0)")
    int closeSoldOut(@Param("productIds") Collection<Long> productIds, @Param("onSale") ProductSaleStatus onSale,
            @Param("soldOut") ProductSaleStatus soldOut, @Param("optionOnSale") ProductOptionStatus optionOnSale,
            @Param("now") LocalDateTime now);
}
