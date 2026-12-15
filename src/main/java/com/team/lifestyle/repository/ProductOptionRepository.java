package com.team.lifestyle.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;

import jakarta.persistence.LockModeType;

public interface ProductOptionRepository extends JpaRepository<ProductOptionEntity, Long> {

    // enabled = 'Y'인 옵션만 (삭제된 옵션 제외)
    List<ProductOptionEntity> findByProductIdAndEnabledOrderByProductOptionIdAsc(Long productId, String enabled);

    // 관리자 상품 수정: 지운 옵션(enabled='N')까지 모두. 같은 이름의 옵션을 되살리거나 이름 겹침을 확인할 때
    List<ProductOptionEntity> findByProductIdOrderByProductOptionIdAsc(Long productId);

    // 관리자 재고 수정: 옵션 행을 잠그고 읽는다 (SELECT ... FOR UPDATE)
    // 결제의 재고 빼기(deductStock)도 같은 행을 UPDATE하므로, 둘이 동시에 오면 한쪽이 끝날 때까지 기다린다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ProductOptionEntity o where o.productOptionId = :optionId")
    Optional<ProductOptionEntity> findForUpdate(@Param("optionId") Long optionId);

    // 관리자 판매 재개: 상품의 사용 중인 옵션을 모두 잠그고 읽는다 (재고를 확인하는 동안 재고가 바뀌지 않게)
    // 옵션 번호 순서로 잠근다 → 결제·재고 수정과 같은 순서(옵션 → 상품)라 서로 기다리다 멈추지 않는다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ProductOptionEntity o where o.productId = :productId and o.enabled = 'Y' order by o.productOptionId")
    List<ProductOptionEntity> findAllForUpdate(@Param("productId") Long productId);

    // 관리자 상품 목록: 상품별 재고 합계·옵션 수·품절 옵션 수 (삭제된 옵션 제외)
    @Query("select o.productId as productId, coalesce(sum(o.stock), 0) as totalStock, count(o) as optionCount, "
            + "count(case when o.optionStatus = :soldOut then 1 end) as soldOutCount "
            + "from ProductOptionEntity o where o.productId in :productIds and o.enabled = 'Y' group by o.productId")
    List<StockSummary> summarizeStock(@Param("productIds") Collection<Long> productIds,
            @Param("soldOut") ProductOptionStatus soldOut);

    interface StockSummary {
        Long getProductId();
        Long getTotalStock();
        Long getOptionCount();
        Long getSoldOutCount();
    }

    // 주문 취소: 재고를 되돌리고, 품절(SOLD_OUT)이었던 옵션은 다시 판매중(ON_SALE)으로 (명세 F-ORD-05)
    // 판매중지(STOPPED)는 관리자가 일부러 멈춘 것이라 그대로 둔다
    // stock = stock + :quantity 를 DB가 계산하므로 다른 주문이 동시에 재고를 바꿔도 값이 덮어써지지 않는다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ProductOptionEntity o set o.stock = o.stock + :quantity, "
            + "o.optionStatus = case when o.optionStatus = :soldOut then :onSale else o.optionStatus end "
            + "where o.productOptionId = :optionId")
    int restoreStock(@Param("optionId") Long optionId, @Param("quantity") int quantity,
            @Param("soldOut") ProductOptionStatus soldOut, @Param("onSale") ProductOptionStatus onSale);

    // 결제하기: 재고를 뺀다. 아래 조건을 모두 만족할 때만 (아니면 0줄)
    //   사용 중인 옵션 + 옵션 판매중 + 상품 판매중 + 재고 >= 수량
    // 재고가 딱 0이 되면 옵션을 품절(SOLD_OUT)로. SET의 오른쪽은 모두 "바꾸기 전" 값으로 계산된다
    // 마지막 1개를 두 사람이 동시에 사도, 두 번째 UPDATE는 첫 번째가 끝난 뒤의 재고(0)로 조건을 다시 봐서 0줄이 된다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ProductOptionEntity o set o.stock = o.stock - :quantity, "
            + "o.optionStatus = case when o.stock - :quantity = 0 then :soldOut else o.optionStatus end "
            + "where o.productOptionId = :optionId and o.enabled = 'Y' and o.optionStatus = :onSale "
            + "and o.stock >= :quantity "
            + "and exists (select p.productId from ProductEntity p where p.productId = o.productId and p.saleStatus = :productOnSale)")
    int deductStock(@Param("optionId") Long optionId, @Param("quantity") int quantity,
            @Param("onSale") ProductOptionStatus onSale, @Param("soldOut") ProductOptionStatus soldOut,
            @Param("productOnSale") ProductSaleStatus productOnSale);
}
