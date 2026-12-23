package com.team.lifestyle.rag.vector;

import java.time.LocalDateTime;

// 동기화 목록의 한 줄. nextRetryAt이 null인 FAILED는 자동으로는 더 안 하므로 관리자가 다시 하기를 눌러야 한다
public record VectorSyncItem(Long productId, String productName, String operationType, String syncStatus,
                             Integer retryCount, String errorMessage, LocalDateTime nextRetryAt, LocalDateTime updatedAt) {
}
