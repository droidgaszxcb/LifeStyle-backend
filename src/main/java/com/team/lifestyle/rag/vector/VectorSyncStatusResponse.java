package com.team.lifestyle.rag.vector;

import com.team.lifestyle.dto.PageResponseDto;

// pending: 대기, done: 완료, failed: 실패, notRegistered: 판매 중인데 아직 줄이 없는 상품 (전체 임베딩을 눌러야 함)
public record VectorSyncStatusResponse(long pending, long done, long failed, long notRegistered,
                                       PageResponseDto<VectorSyncItem> products) {
}
