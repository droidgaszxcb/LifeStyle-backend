package com.team.lifestyle.rag.vector;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductEmbeddingService {

    private final ProductDocumentService productDocumentService;
    private final VectorStore vectorStore;

    // 상품 하나를 Document로 바꿔서 임베딩한 뒤 vector_store에 저장
    public void embed(Long productId) {
        Document doc = productDocumentService.toDocument(productId);
        vectorStore.add(List.of(doc));
    }

    // 상품 하나의 벡터를 vector_store에서 지운다. 원래 없어도 오류가 나지 않는다
    public void delete(Long productId) {
        vectorStore.delete(List.of(ProductDocumentService.documentId(productId)));
    }
}
