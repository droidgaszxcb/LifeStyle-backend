package com.team.lifestyle.RAG;

import com.team.lifestyle.enums.ProductSaleStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductEmbeddingService {

    // 한 번에 vectorStore.add에 넘기는 상품 수
    private static final int CHUNK_SIZE = 50;
    // Gemini 임베딩 한도: 1분에 100건 -> 50건 보내고 35초 쉬기
    private static final long WAIT_MILLIS = 35_000;

    private final ProductDocumentService productDocumentService;
    private final VectorStore vectorStore;
    private final VectorProductRepository vectorProductRepository;

    // 상품 하나를 Document로 바꿔서 임베딩한 뒤 vector_store에 저장
    public void embed(Long productId) {
        Document doc = productDocumentService.toDocument(productId);
        vectorStore.add(List.of(doc));
    }

    public List<Long> embedAll() {
        List<Long> ids = vectorProductRepository.findIdBySaleStatus(
                List.of(ProductSaleStatus.ON_SALE, ProductSaleStatus.SOLD_OUT));
        List<Long> failed = new ArrayList<>();

        for (int i = 0; i < ids.size(); i += CHUNK_SIZE) {
            // 마지막 묶음은 50개가 안 될 수 있어서 Math.min으로 끝을 잘랐음
            List<Long> chunk = ids.subList(i, Math.min(i + CHUNK_SIZE, ids.size()));

            try {
                List<Document> docs = chunk.stream()
                        .map(id -> productDocumentService.toDocument(id))
                        .toList();
                vectorStore.add(docs);
                log.info("임베딩 저장 {}/{}", i + chunk.size(), ids.size());
            } catch (Exception e) {
                //에러 출력
                log.warn("임베딩 실패: 상품 {}~{}, 원인: {}",
                        chunk.get(0), chunk.get(chunk.size() - 1), e.getMessage());
                failed.addAll(chunk);
            }

            if (i + CHUNK_SIZE < ids.size()) {
                sleep(WAIT_MILLIS);
            }
        }
        return failed;
    }

    // Gemini 임베딩 요청 대기
    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("임베딩 대기 중 중단됨", e);
        }
    }
}
