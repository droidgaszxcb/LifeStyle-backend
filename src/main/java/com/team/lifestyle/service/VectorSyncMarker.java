package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

// 상품의 임베딩 대상 정보(이름·설명·소재·태그 등)가 바뀌었을 때 "벡터를 다시 만들어야 함"으로 표시한다
// tblVectorSync는 상품당 한 줄(UNIQUE productId). 실제 임베딩·재시도는 벡터 동기화 기능(F-DAT)이 맡는다
// - 이미 줄이 있는 상품만: PENDING으로 돌리고 sourceVersion을 올린다 (처리하는 쪽이 최신 원본인지 확인하는 번호)
// - 새로 등록한 상품은 markCreated가 줄을 만든다
// - 줄이 없는 상품(더미 데이터)은 아직 임베딩 전이라 건드리지 않는다 (기존 상품 일괄 임베딩 F-DAT-05가 "기록 없는 상품"을 처리)
// - 삭제 작업(DELETE)이 걸린 상품은 태그가 바뀌어도 그대로 둔다 (판매 중지·삭제로 벡터에서 뺀 상품)
// @Repository: DB 오류를 스프링 오류로 바꿔 줘야 GlobalExceptionHandler가 400·409로 구분할 수 있다 (@Component면 모두 500이 된다)
@Repository
public class VectorSyncMarker {

    @PersistenceContext
    private EntityManager entityManager;

    // 상품 등록: 벡터를 처음 만들도록 새 줄을 넣는다. vectorSyncId는 DB 기본값(시퀀스)이 채운다
    // documentKey는 벡터 문서 번호. 한 번 정하면 바뀌지 않아서 수정·재생성 때 같은 문서를 덮어쓸 수 있다
    public void markCreated(Long productId, LocalDateTime now) {
        entityManager.createNativeQuery("""
                INSERT INTO tblVectorSync
                       (productId, documentKey, operationType, syncStatus, retryCount, sourceVersion, updatedAt)
                VALUES (:productId, :documentKey, 'CREATE', 'PENDING', 0, 1, :now)
                """)
                .setParameter("productId", productId)
                .setParameter("documentKey", UUID.randomUUID().toString())
                .setParameter("now", now)
                .executeUpdate();
    }

    // 상품 수정: 임베딩 대상 정보가 바뀐 상품의 벡터를 다시 만들도록 표시 (줄이 없거나 삭제 작업이면 그대로)
    public int markUpdated(Long productId, LocalDateTime now) {
        return entityManager.createNativeQuery("""
                UPDATE tblVectorSync
                   SET operationType = CASE WHEN syncStatus = 'DONE' THEN 'UPDATE' ELSE operationType END,
                       syncStatus = 'PENDING', retryCount = 0, sourceVersion = sourceVersion + 1,
                       errorMessage = NULL, nextRetryAt = NULL, updatedAt = :now
                 WHERE productId = :productId AND operationType <> 'DELETE'
                """)
                .setParameter("productId", productId)
                .setParameter("now", now)
                .executeUpdate();
    }

    // 이 태그가 붙은 상품(삭제된 상품 제외)의 벡터를 다시 만들도록 표시. 표시한 줄 수를 돌려준다
    public int markProductsWithTag(Long tagId, LocalDateTime now) {
        return entityManager.createNativeQuery("""
                UPDATE tblVectorSync v
                   SET operationType = CASE WHEN v.syncStatus = 'DONE' THEN 'UPDATE' ELSE v.operationType END,
                       syncStatus = 'PENDING', retryCount = 0, sourceVersion = v.sourceVersion + 1,
                       errorMessage = NULL, nextRetryAt = NULL, updatedAt = :now
                 WHERE v.operationType <> 'DELETE'
                   AND v.productId IN (SELECT pt.productId FROM tblProductTag pt
                                         JOIN tblProduct p ON p.productId = pt.productId
                                        WHERE pt.tagId = :tagId AND p.saleStatus <> 'DELETED')
                """)
                .setParameter("tagId", tagId)
                .setParameter("now", now)
                .executeUpdate();
    }

    // 판매 중지·삭제: 이 상품의 벡터를 지우도록 표시. 줄이 없으면 만든 벡터도 없으므로 할 일이 없다
    public int markRemoved(Long productId, LocalDateTime now) {
        return entityManager.createNativeQuery("""
                UPDATE tblVectorSync
                   SET operationType = 'DELETE', syncStatus = 'PENDING', retryCount = 0, sourceVersion = sourceVersion + 1,
                       errorMessage = NULL, nextRetryAt = NULL, updatedAt = :now
                 WHERE productId = :productId AND operationType <> 'DELETE'
                """)
                .setParameter("productId", productId)
                .setParameter("now", now)
                .executeUpdate();
    }

    // 판매 재개: 지우기로 한(또는 이미 지운) 벡터를 최신 상품 정보로 다시 만들도록 표시
    // 아직 안 지워졌어도 CREATE로 둔다 (문서 번호 documentKey가 같아서 있으면 덮어쓰고 없으면 새로 만든다)
    public int markRestored(Long productId, LocalDateTime now) {
        return entityManager.createNativeQuery("""
                UPDATE tblVectorSync
                   SET operationType = 'CREATE', syncStatus = 'PENDING', retryCount = 0, sourceVersion = sourceVersion + 1,
                       errorMessage = NULL, nextRetryAt = NULL, updatedAt = :now
                 WHERE productId = :productId AND operationType = 'DELETE'
                """)
                .setParameter("productId", productId)
                .setParameter("now", now)
                .executeUpdate();
    }
}
