package com.team.lifestyle.rag.recommend;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductSearchService {

    private final double SIMILARITY_THRESHOLD = 0.61;

    private final VectorStore vectorStore;


    // 질문과 뜻이 가까운 상품 Document를 top N개 찾는다
    // topCategory: "의류" 또는 "가구". null이면 전체에서 찾는다
    public List<Document> search(String query, String topCategory, int topK) {
        SearchRequest.Builder builder = SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThreshold((SIMILARITY_THRESHOLD));

        if (topCategory != null) {
            // metadata의 topCategory가 같은 것만 남긴다 (SQL의 WHERE로 들어감)
            builder.filterExpression(
                    new FilterExpressionBuilder().eq("topCategory", topCategory).build());
        }
        return vectorStore.similaritySearch(builder.build());
    }

}
