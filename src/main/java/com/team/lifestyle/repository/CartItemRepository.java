package com.team.lifestyle.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.CartItemEntity;

public interface CartItemRepository extends JpaRepository<CartItemEntity, Long> {

    // 내 장바구니 (최근 담은 순)
    List<CartItemEntity> findByMemberIdOrderByCreatedAtDescCartItemIdDesc(Long memberId);

    Optional<CartItemEntity> findByMemberIdAndProductOptionId(Long memberId, Long productOptionId);

    // 담기: 없으면 새로 넣고, 같은 옵션이 있으면 수량을 합친다 (한 문장이라 두 번 빨리 눌러도 안전)
    // 합친 수량이 maxQuantity(재고와 99 중 작은 값)를 넘으면 바꾸지 않고 0을 돌려준다
    // clearAutomatically: 실행 후 JPA가 들고 있던 옛 수량을 버리고 다음 조회 때 DB에서 새로 읽게 한다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO tblCartItem (cartItemId, memberId, productOptionId, quantity, createdAt) "
            + "VALUES (nextval('seqCartItem'), :memberId, :optionId, :quantity, :createdAt) "
            + "ON CONFLICT (memberId, productOptionId) "
            + "DO UPDATE SET quantity = tblCartItem.quantity + EXCLUDED.quantity "
            + "WHERE tblCartItem.quantity + EXCLUDED.quantity <= :maxQuantity", nativeQuery = true)
    int addOrMerge(@Param("memberId") Long memberId, @Param("optionId") Long optionId,
            @Param("quantity") int quantity, @Param("maxQuantity") int maxQuantity,
            @Param("createdAt") LocalDateTime createdAt);

    // 여러 항목 삭제. 내 항목만 지운다 (다른 회원 번호는 조건에 안 걸려 그대로 남음)
    @Modifying
    @Query("delete from CartItemEntity c where c.memberId = :memberId and c.cartItemId in :ids")
    int deleteMine(@Param("memberId") Long memberId, @Param("ids") List<Long> ids);

    // 회원 탈퇴: 이 회원의 장바구니 전부 삭제
    @Modifying
    @Query("delete from CartItemEntity c where c.memberId = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);
}
