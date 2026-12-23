package com.team.lifestyle.rag.vector;

import com.team.lifestyle.enums.ProductSaleStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

public interface VectorSyncRepository extends JpaRepository<VectorSyncEntity, Long> {

    // 지금 처리할 줄: 대기 중이거나, 실패했는데 다시 해 볼 시각이 된 것. 오래된 것부터
    @Query("""
            select v from VectorSyncEntity v
             where v.productId is not null
               and (v.syncStatus = 'PENDING' or (v.syncStatus = 'FAILED' and v.nextRetryAt <= :now))
             order by v.updatedAt, v.vectorSyncId
            """)
    List<VectorSyncEntity> findTargets(@Param("now") LocalDateTime now, Limit limit);

    // sourceVersion까지 같아야 완료로 바꾼다
    // 임베딩하는 사이에 상품이 또 바뀌면 번호가 달라져서 대기로 남고, 다음 차례에 최신 내용으로 다시 한다
    @Modifying
    @Transactional
    @Query("""
            update VectorSyncEntity v
               set v.syncStatus = 'DONE', v.documentKey = :documentKey, v.retryCount = 0,
                   v.errorMessage = null, v.nextRetryAt = null, v.updatedAt = :now
             where v.vectorSyncId = :id and v.sourceVersion = :version
            """)
    int markDone(@Param("id") Long id, @Param("version") Long version,
                 @Param("documentKey") String documentKey, @Param("now") LocalDateTime now);

    @Modifying
    @Transactional
    @Query("""
            update VectorSyncEntity v
               set v.syncStatus = 'FAILED', v.retryCount = v.retryCount + 1,
                   v.errorMessage = :errorMessage, v.nextRetryAt = :nextRetryAt, v.updatedAt = :now
             where v.vectorSyncId = :id and v.sourceVersion = :version
            """)
    int markFailed(@Param("id") Long id, @Param("version") Long version, @Param("errorMessage") String errorMessage,
                   @Param("nextRetryAt") LocalDateTime nextRetryAt, @Param("now") LocalDateTime now);

    // 관리자가 "다시 하기"를 눌렀을 때
    @Modifying
    @Transactional
    @Query("""
            update VectorSyncEntity v
               set v.syncStatus = 'PENDING', v.retryCount = 0,
                   v.errorMessage = null, v.nextRetryAt = null, v.updatedAt = :now
             where v.productId = :productId
            """)
    int markRetry(@Param("productId") Long productId, @Param("now") LocalDateTime now);

    // 판매 중인데 아직 줄이 없는 상품
    @Query("""
            select p.productId from ProductEntity p
             where p.saleStatus in :statuses
               and not exists (select 1 from VectorSyncEntity v where v.productId = p.productId)
             order by p.productId
            """)
    List<Long> findProductIdsWithoutRow(@Param("statuses") List<ProductSaleStatus> statuses);

    // 이미 저장된 벡터의 글. 없으면 null
    @Query(value = "select content from vector_store where id = cast(:documentKey as uuid)", nativeQuery = true)
    String findSavedText(@Param("documentKey") String documentKey);

    @Query("select count(v) from VectorSyncEntity v where v.productId is not null and v.syncStatus = :status")
    long countByStatus(@Param("status") String status);

    @Query("""
            select new com.team.lifestyle.rag.vector.VectorSyncItem(v.productId, p.productName, v.operationType, v.syncStatus,
                       v.retryCount, v.errorMessage, v.nextRetryAt, v.updatedAt)
              from VectorSyncEntity v join ProductEntity p on p.productId = v.productId
             where v.syncStatus = :status
             order by v.updatedAt desc, v.vectorSyncId desc
            """)
    Page<VectorSyncItem> findItems(@Param("status") String status, Pageable pageable);
}
