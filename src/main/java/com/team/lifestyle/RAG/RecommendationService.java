package com.team.lifestyle.RAG;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;


@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private static final int MAX_QUESTION_LENGTH = 300;
    private static final int RESULT_SIZE = 10; // 화면에 보여 줄 갯수
    private static final int SEARCH_SIZE = 100; // 가격으로 많이 걸러져도 남도록 넉넉히

    private final QueryAnalysisService queryAnalysisService;
    private final ProductSearchService productSearchService;
    private final ProductQueryRepository productQueryRepository;
    private final ProductService productService;

    //Gemini를 기다리는 동안 DB연결을 잡으면 안 됨 -> @Transactional X
    public RecommendationResponse recommend(String question, Long memberId) {
        validate(question);

        // 1. 질문 다듬기
        QueryAnalysis analysis = analyze(question.trim());
        if (!analysis.searchable()) {
            return RecommendationResponse.empty("남성 의류와 가구만 판매중입니다. 다른 상품은 조금만 기다려 주세요.");
        }

        // 2. 벡터 검색 (비슷한 순서대로 상품 번호만 꺼내기)
        List<Long> productIds = searchProductIds(analysis);

        // 3. RDB에서 지금 상태 확인
        List<ProductEntity> products = findVisibleProducts(productIds, analysis);
        if (products.isEmpty()) {
            return RecommendationResponse.empty("조건에 맞는 상품을 찾지 못했어요. 조금만 더 자세히 말씀해 주세요.");
        }

        // 4. 상품 카드로 바꾸기
        return new RecommendationResponse("상품 " + products.size() + "개를 찾았어요.",
                productService.toCards(products, memberId));
    }

        private void validate (String question){
            if (question == null || question.isBlank()) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "question", "찾는 상품을 입력해 주세요.");
            }
            if (question.length() > MAX_QUESTION_LENGTH) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "question", MAX_QUESTION_LENGTH + "자까지 입력할 수 있습니다.");
            }
        }

        private QueryAnalysis analyze (String question){
            try {
                return Objects.requireNonNull(queryAnalysisService.analysis(question), "분석 결과가 비어 있음");
            } catch (RuntimeException e) {
                log.error("질문 분석 실패", e);
                throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            }
        }

        private List<Long> searchProductIds (QueryAnalysis analysis){
            try {
                List<Document> documents = productSearchService.search(
                        analysis.searchQuery(), analysis.categoryFilter(), SEARCH_SIZE);
                return documents.stream()
                        .map(document -> ((Number) document.getMetadata().get("productId")).longValue()).toList();
            } catch (RuntimeException e) {
                log.error("벡터 검색 실패", e);
                throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            }
        }

        private List<ProductEntity> findVisibleProducts(List<Long> productIds, QueryAnalysis analysis) {
            Map<Long, ProductEntity> productById = productQueryRepository.findAllWithBrand(productIds).stream()
                    .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity()));

            return productIds.stream()
                    .map(productById::get)
                    .filter(Objects::nonNull)
                    .filter(product -> ProductService.VISIBLE_STATUSES.contains(product.getSaleStatus()))
                    .filter(product -> analysis.matchesPrice(product.getBasePrice()))
                    .limit(RESULT_SIZE)
                    .toList();
        }


}

