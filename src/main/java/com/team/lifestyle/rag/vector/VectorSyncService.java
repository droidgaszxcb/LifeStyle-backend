package com.team.lifestyle.rag.vector;

import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

// 상품이 바뀌면 벡터도 맞춰서 바뀌어야 함
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorSyncService {

    // 10초마다 10개 = 1분에 60개. Gemini 한도(1분 100개) 안에서 손님 검색 몫을 남겨 둔다
    private static final int BATCH_SIZE = 10;
    private static final int MAX_RETRY = 5;
    private static final int MAX_ERROR_LENGTH = 1000;
    private static final List<String> STATUSES = List.of("PENDING", "DONE", "FAILED");

    private final VectorSyncRepository vectorSyncRepository;
    private final ProductDocumentService productDocumentService;
    private final ProductEmbeddingService productEmbeddingService;

    // 처리할 상품을 조금씩 꺼내서 벡터를 갱신한다 (VectorSyncScheduler가 10초마다 부름)
    // Gemini를 기다리는 동안 DB 연결을 잡으면 안 됨 -> @Transactional X
    public void syncPending() {
        for (VectorSyncEntity row : vectorSyncRepository.findTargets(LocalDateTime.now(), Limit.of(BATCH_SIZE))) {
            sync(row);
        }
    }

    private void sync(VectorSyncEntity row) {
        Long productId = row.getProductId();
        try {
            if ("DELETE".equals(row.getOperationType())) {
                productEmbeddingService.delete(productId);
            } else {
                productEmbeddingService.embed(productId); // 같은 번호로 저장해서 있으면 덮어쓴다
            }
            vectorSyncRepository.markDone(row.getVectorSyncId(), row.getSourceVersion(),
                    ProductDocumentService.documentId(productId), LocalDateTime.now());
        } catch (RuntimeException e) {
            // 하나가 실패해도 나머지는 계속한다
            log.warn("벡터 갱신 실패: 상품 {}, {}번째", productId, row.getRetryCount() + 1, e);
            vectorSyncRepository.markFailed(row.getVectorSyncId(), row.getSourceVersion(), errorMessage(e),
                    nextRetryAt(row.getRetryCount()), LocalDateTime.now());
        }
    }

    // 1분, 5분, 25분, 125분, 625분 뒤에 다시 한다. 그래도 안 되면 null (관리자가 다시 하기를 눌러야 함)
    private LocalDateTime nextRetryAt(int failedCount) {
        if (failedCount >= MAX_RETRY) {
            return null;
        }
        return LocalDateTime.now().plusMinutes((long) Math.pow(5, failedCount));
    }

    private String errorMessage(RuntimeException e) {
        String message = e.getClass().getSimpleName() + ": " + e.getMessage();
        return message.substring(0, Math.min(message.length(), MAX_ERROR_LENGTH));
    }

    // 전체 임베딩: 아직 줄이 없는 상품을 표에 넣는다. 실제 임베딩은 syncPending이 나눠서 한다
    // 벡터가 이미 있고 글도 지금 상품 정보와 같으면 완료로 적어서 Gemini를 다시 부르지 않는다
    public VectorBulkResponse registerMissing() {
        List<VectorSyncEntity> rows = new ArrayList<>();
        int alreadySaved = 0;

        for (Long productId : vectorSyncRepository.findProductIdsWithoutRow(ProductService.VISIBLE_STATUSES)) {
            Document document = productDocumentService.toDocument(productId);
            boolean latest = document.getText().equals(vectorSyncRepository.findSavedText(document.getId()));
            rows.add(VectorSyncEntity.create(productId, document.getId(), latest ? "DONE" : "PENDING"));
            if (latest) {
                alreadySaved++;
            }
        }

        vectorSyncRepository.saveAll(rows);
        return new VectorBulkResponse(alreadySaved, rows.size() - alreadySaved);
    }

    public VectorSyncStatusResponse getStatus(String status, int page, int size) {
        if (!STATUSES.contains(status)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "status", "PENDING, DONE, FAILED 중 하나여야 합니다.");
        }
        Page<VectorSyncItem> items = vectorSyncRepository.findItems(status,
                PageResponseDto.toPageRequest(page, size, Sort.unsorted()));

        return new VectorSyncStatusResponse(
                vectorSyncRepository.countByStatus("PENDING"),
                vectorSyncRepository.countByStatus("DONE"),
                vectorSyncRepository.countByStatus("FAILED"),
                vectorSyncRepository.findProductIdsWithoutRow(ProductService.VISIBLE_STATUSES).size(),
                PageResponseDto.from(items, Function.identity()));
    }

    // 다시 하기: 대기로 돌려놓으면 10초 안에 syncPending이 처리한다
    public void retry(Long productId) {
        if (vectorSyncRepository.markRetry(productId, LocalDateTime.now()) == 0) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
    }
}
