package com.team.lifestyle.rag.vector;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// 상품마다 "벡터를 갱신해야 하는지"를 적어 둔 표. 상품 하나에 한 줄
// 표시를 남기는 쪽: VectorSyncMarker (관리자가 상품을 등록, 수정, 삭제할 때)
// 표시를 보고 처리하는 쪽: VectorSyncService
@Entity
@Table(name = "tblVectorSync")
@Getter
@NoArgsConstructor
public class VectorSyncEntity {

    @Id
    @SequenceGenerator(name = "seqVectorSync", sequenceName = "seqVectorSync", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seqVectorSync")
    private Long vectorSyncId;
    private Long productId;
    @Column(nullable = false, length = 36)
    private String documentKey;     // vector_store의 id
    @Column(nullable = false, length = 20)
    private String operationType;   // CREATE, UPDATE, DELETE
    @Column(nullable = false, length = 20)
    private String syncStatus;      // PENDING(대기), DONE(완료), FAILED(실패)
    @Column(nullable = false)
    private Integer retryCount;     // 실패한 횟수
    @Column(nullable = false)
    private Long sourceVersion;     // 상품이 바뀔 때마다 1씩 커지는 번호
    @Column(length = 1000)
    private String errorMessage;
    @Column(nullable = false)
    private LocalDateTime updatedAt;
    private LocalDateTime nextRetryAt;  // 실패했을 때 다시 해 볼 시각

    // 아직 줄이 없는 상품의 첫 줄
    public static VectorSyncEntity create(Long productId, String documentKey, String syncStatus) {
        VectorSyncEntity entity = new VectorSyncEntity();
        entity.productId = productId;
        entity.documentKey = documentKey;
        entity.operationType = "CREATE";
        entity.syncStatus = syncStatus;
        entity.retryCount = 0;
        entity.sourceVersion = 1L;
        entity.updatedAt = LocalDateTime.now();
        return entity;
    }
}
