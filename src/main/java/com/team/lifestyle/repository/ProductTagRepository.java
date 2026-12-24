package com.team.lifestyle.repository;

import java.util.List;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.ProductTagEntity;
import com.team.lifestyle.enums.ProductSaleStatus;

public interface ProductTagRepository extends JpaRepository<ProductTagEntity, Long> {

    List<ProductTagEntity> findByProductId(Long productId);

    // 상품에 붙은 태그 중 사용 중지된 태그 번호 (상품을 수정해도 이 연결은 남긴다)
    @Query("select t.tagId from ProductTagEntity pt, TagEntity t "
            + "where t.tagId = pt.tagId and pt.productId = :productId and t.enabled <> 'Y'")
    Set<Long> findDisabledTagIds(@Param("productId") Long productId);

    // 태그별 연결된 상품 수 (삭제된 상품 제외). 관리자 태그 목록의 "상품 N개"
    @Query("select pt.tagId as tagId, count(pt) as productCount from ProductTagEntity pt, ProductEntity p "
            + "where p.productId = pt.productId and p.saleStatus <> :deleted group by pt.tagId")
    List<TagUsage> countProductsByTag(@Param("deleted") ProductSaleStatus deleted);

    // 한 태그에 연결된 상품 수 (삭제된 상품 제외). 태그 수정 때 "영향받은 상품 수"
    @Query("select count(pt) from ProductTagEntity pt, ProductEntity p "
            + "where p.productId = pt.productId and pt.tagId = :tagId and p.saleStatus <> :deleted")
    long countProducts(@Param("tagId") Long tagId, @Param("deleted") ProductSaleStatus deleted);

    // 여러 상품의 사용 중인 태그 이름을 한 번에 (상품 카드의 #태그). 순서는 상세 API와 같이 분류 → 태그 번호
    @Query("select pt.productId as productId, t.tagName as tagName from ProductTagEntity pt, TagEntity t "
            + "where t.tagId = pt.tagId and pt.productId in :productIds and t.enabled = 'Y' "
            + "order by pt.productId, t.tagGroupId, t.tagId")
    List<ProductTagName> findEnabledTagNames(@Param("productIds") List<Long> productIds);

    interface ProductTagName {
        Long getProductId();

        String getTagName();
    }

    interface TagUsage {
        Long getTagId();

        Long getProductCount();
    }
}
