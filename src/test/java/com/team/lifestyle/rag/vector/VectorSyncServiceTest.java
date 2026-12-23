package com.team.lifestyle.rag.vector;

import com.team.lifestyle.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 가짜 DB와 가짜 Gemini로 확인하므로 언제든 돌릴 수 있다
class VectorSyncServiceTest {

    private final VectorSyncRepository repository = mock(VectorSyncRepository.class);
    private final ProductDocumentService documentService = mock(ProductDocumentService.class);
    private final ProductEmbeddingService embeddingService = mock(ProductEmbeddingService.class);
    private final VectorSyncService service = new VectorSyncService(repository, documentService, embeddingService);

    private VectorSyncEntity row(long productId, String operationType, int retryCount) {
        VectorSyncEntity row = VectorSyncEntity.create(productId, "처음 번호", "PENDING");
        ReflectionTestUtils.setField(row, "vectorSyncId", productId + 100);
        ReflectionTestUtils.setField(row, "operationType", operationType);
        ReflectionTestUtils.setField(row, "retryCount", retryCount);
        return row;
    }

    @Test
    @DisplayName("등록, 수정은 다시 임베딩하고 삭제는 벡터를 지운다")
    void embedOrDelete() {
        when(repository.findTargets(any(), any())).thenReturn(List.of(row(1, "UPDATE", 0), row(2, "DELETE", 0)));

        service.syncPending();

        verify(embeddingService).embed(1L);
        verify(embeddingService).delete(2L);
        verify(repository).markDone(eq(101L), eq(1L), eq(ProductDocumentService.documentId(1L)), any());
        verify(repository).markDone(eq(102L), eq(1L), eq(ProductDocumentService.documentId(2L)), any());
    }

    @Test
    @DisplayName("하나가 실패해도 다음 상품은 계속하고, 실패한 것은 1분 뒤로 미룬다")
    void continueAfterFailure() {
        when(repository.findTargets(any(), any())).thenReturn(List.of(row(1, "CREATE", 0), row(2, "CREATE", 0)));
        doThrow(new RuntimeException("429")).when(embeddingService).embed(1L);

        service.syncPending();

        ArgumentCaptor<LocalDateTime> nextRetryAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).markFailed(eq(101L), eq(1L), contains("429"), nextRetryAt.capture(), any());
        assertTrue(nextRetryAt.getValue().isAfter(LocalDateTime.now().plusSeconds(50)));
        assertTrue(nextRetryAt.getValue().isBefore(LocalDateTime.now().plusSeconds(70)));
        verify(repository, never()).markDone(eq(101L), anyLong(), any(), any());
        verify(repository).markDone(eq(102L), eq(1L), any(), any());
    }

    @Test
    @DisplayName("다섯 번 다시 해도 안 되면 자동으로는 더 하지 않는다")
    void stopAfterMaxRetry() {
        when(repository.findTargets(any(), any())).thenReturn(List.of(row(1, "CREATE", 5)));
        doThrow(new RuntimeException("429")).when(embeddingService).embed(1L);

        service.syncPending();

        verify(repository).markFailed(eq(101L), eq(1L), any(), isNull(), any());
    }

    @Test
    @DisplayName("전체 임베딩: 벡터가 최신이면 완료, 글이 다르거나 벡터가 없으면 대기")
    void registerMissing() {
        when(repository.findProductIdsWithoutRow(any())).thenReturn(List.of(1L, 2L, 3L));
        for (long id = 1; id <= 3; id++) {
            when(documentService.toDocument(id)).thenReturn(Document.builder().id("문서" + id).text("지금 글").build());
        }
        when(repository.findSavedText("문서1")).thenReturn("지금 글");
        when(repository.findSavedText("문서2")).thenReturn("예전 글");

        assertEquals(new VectorBulkResponse(1, 2), service.registerMissing());
    }

    @Test
    @DisplayName("없는 상태값은 400, 등록 안 된 상품의 다시 하기는 404")
    void invalidRequests() {
        assertEquals(400, assertThrows(BusinessException.class, () -> service.getStatus("없음", 1, 20))
                .getErrorCode().getStatus().value());
        assertEquals(404, assertThrows(BusinessException.class, () -> service.retry(1L))
                .getErrorCode().getStatus().value());
    }
}
