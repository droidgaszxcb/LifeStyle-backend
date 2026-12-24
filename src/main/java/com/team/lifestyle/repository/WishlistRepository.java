package com.team.lifestyle.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.WishlistEntity;
import com.team.lifestyle.enums.ProductSaleStatus;

public interface WishlistRepository extends JpaRepository<WishlistEntity, Long> {

    boolean existsByMemberIdAndProductId(Long memberId, Long productId);

    // 찜 등록. 이미 있으면 아무것도 안 한다 (UNIQUE(memberId, productId) + ON CONFLICT DO NOTHING)
    // 두 번 빠르게 눌러도 오류 없이 한 건만 남는다. 넣었으면 1, 이미 있었으면 0
    @Modifying
    @Query(value = "INSERT INTO tblWishlist (wishlistId, memberId, productId, createdAt) "
            + "VALUES (nextval('seqWishlist'), :memberId, :productId, :createdAt) "
            + "ON CONFLICT (memberId, productId) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("memberId") Long memberId, @Param("productId") Long productId,
            @Param("createdAt") LocalDateTime createdAt);

    // 찜 해제. 지운 개수 (없으면 0)
    @Modifying
    @Query("delete from WishlistEntity w where w.memberId = :memberId and w.productId = :productId")
    int deleteByMemberIdAndProductId(@Param("memberId") Long memberId, @Param("productId") Long productId);

    // 내 찜 목록 (최신순). 삭제된 상품은 빼고, 판매 중지·품절 상품은 남긴다 (명세 F-WIS-02)
    @Query(value = "select w from WishlistEntity w, ProductEntity p "
            + "where p.productId = w.productId and w.memberId = :memberId and p.saleStatus <> :deleted "
            + "order by w.createdAt desc, w.wishlistId desc",
            countQuery = "select count(w) from WishlistEntity w, ProductEntity p "
                    + "where p.productId = w.productId and w.memberId = :memberId and p.saleStatus <> :deleted")
    Page<WishlistEntity> findVisibleByMemberId(@Param("memberId") Long memberId,
            @Param("deleted") ProductSaleStatus deleted, Pageable pageable);

    // 여러 상품 중 이 회원이 찜한 상품 번호 (상품 카드의 하트 표시용)
    @Query("select w.productId from WishlistEntity w where w.memberId = :memberId and w.productId in :productIds")
    List<Long> findWishedProductIds(@Param("memberId") Long memberId, @Param("productIds") List<Long> productIds);

    // 회원 탈퇴: 이 회원의 찜 전부 삭제
    @Modifying
    @Query("delete from WishlistEntity w where w.memberId = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);
}
