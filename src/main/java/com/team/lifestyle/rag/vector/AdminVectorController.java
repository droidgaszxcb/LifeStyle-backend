package com.team.lifestyle.rag.vector;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// /api/admin/** 는 SecurityConfig에서 ADMIN만 (아니면 403, 비로그인 401)
@RestController
@RequestMapping("/api/admin/vectors")
@RequiredArgsConstructor
@Tag(name = "관리자 - AI 검색 벡터", description = "전체 임베딩, 동기화 상태, 다시 하기 (ADMIN만)")
public class AdminVectorController {

    private final VectorSyncService vectorSyncService;

    @Operation(summary = "전체 임베딩",
            description = "아직 등록 안 된 판매 상품을 대기에 넣는다. 벡터가 이미 최신이면 완료로만 적는다. "
                    + "임베딩은 뒤에서 1분에 최대 60개씩 하므로 진행 상황은 동기화 상태로 본다. 여러 번 눌러도 중복 저장되지 않는다")
    @PostMapping("/bulk")
    public VectorBulkResponse registerMissing() {
        return vectorSyncService.registerMissing();
    }

    @Operation(summary = "동기화 상태",
            description = "상태별 개수와 상품 목록. status = FAILED(기본), PENDING, DONE. page는 1부터, size는 1~100")
    @GetMapping("/sync-status")
    public VectorSyncStatusResponse getStatus(
            @RequestParam(name = "status", defaultValue = "FAILED") String status,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return vectorSyncService.getStatus(status, page, size);
    }

    @Operation(summary = "다시 하기", description = "상품 하나를 대기로 돌린다. 10초 안에 다시 처리한다. 204, 등록 안 된 상품 404")
    @PostMapping("/{productId}/retry")
    public ResponseEntity<Void> retry(@PathVariable("productId") Long productId) {
        vectorSyncService.retry(productId);
        return ResponseEntity.noContent().build();
    }
}
