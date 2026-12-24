package com.team.lifestyle.rag.recommend;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;


@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private static final int MAX_QUESTION_LENGTH = 300;
    private static final int RESULT_SIZE = 10; // 화면에 보여 줄 갯수 (LLM 고르기가 실패했을 때)
    private static final int CANDIDATE_SIZE = 20; // LLM에게 읽힐 후보 수
    private static final int SEARCH_SIZE = 100; // 가격으로 많이 걸러져도 남도록 넉넉히

    private final QueryAnalysisService queryAnalysisService;
    private final ProductSearchService productSearchService;
    private final ProductSelectionService productSelectionService;
    private final ProductQueryRepository productQueryRepository;
    private final ProductService productService;
    private final AiSearchUsageService aiSearchUsageService;

    // 추천하고, 성공이든 실패든 이용 기록을 남긴다
    public RecommendationResponse recommend(String question, Long memberId) {
        validate(question);

        LocalDateTime startedAt = aiSearchUsageService.now();
        RecommendationResponse response;
        try {
            response = findProducts(question, memberId);
        } catch (RuntimeException e) {
            aiSearchUsageService.save(memberId, startedAt, e);
            throw e;
        }
        aiSearchUsageService.save(memberId, startedAt, null);
        return response;
    }

    //Gemini를 기다리는 동안 DB연결을 잡으면 안 됨 -> @Transactional X
    private RecommendationResponse findProducts(String question, Long memberId) {
        // 1. 질문 다듬기
        QueryAnalysis analysis = analyze(question.trim());
        if (!analysis.searchable()) {
            return RecommendationResponse.empty("남성 의류와 가구만 판매중입니다. 다른 상품은 조금만 기다려 주세요.");
        }

        // 2. 벡터 검색 (상품 번호 -> 상품 설명 글, 비슷한 순서대로)
        Map<Long, String> textById = searchTexts(analysis);

        // 3. RDB에서 지금 상태 확인
        List<ProductEntity> candidates = findCandidates(List.copyOf(textById.keySet()), analysis);
        if (candidates.isEmpty()) {
            return RecommendationResponse.empty("조건에 맞는 상품을 찾지 못했어요. 조금만 더 자세히 말씀해 주세요.");
        }

        // 4. LLM이 후보를 읽고 고르기
        SelectionResult selection;
        try {
            selection = productSelectionService.select(question, toCandidateText(candidates, textById));
        } catch (RuntimeException e) {
            // 고르기만 실패했으니 검색 결과라도 보여 준다
            log.warn("LLM 고르기 실패, 검색 결과만 보여 줌", e);
            return searchResultOnly(candidates, memberId);
        }

        // 5. LLM 답 검사
        List<ProductPick> picks = keepCandidatesOnly(selection.picks(), candidates);

        // 6. 상품 카드와 추천 이유로 바꾸기
        return toResponse(selection.message(), picks, candidates, memberId);
    }

    private List<ProductPick> keepCandidatesOnly(List<ProductPick> picks, List<ProductEntity> candidates) {
        Set<Long> candidateIds = candidates.stream()
                .map(ProductEntity::getProductId)
                .collect(Collectors.toSet());

        Set<Long> usedIds = new HashSet<>();
        return picks.stream()
                .filter(pick -> candidateIds.contains(pick.productId())) // 지어낸 번호 빼기
                .filter(pick -> usedIds.add(pick.productId()))           // 두 번 나온 번호 빼기
                .toList();
    }

    // LLM에게 읽힐 글. 벡터 글에는 번호와 가격이 없어서 앞에 붙여 준다
    private String toCandidateText(List<ProductEntity> candidates, Map<Long, String> textById) {
        return candidates.stream()
                .map(product -> "상품번호: " + product.getProductId()
                        + "\n가격: " + product.getBasePrice() + "원"
                        + "\n" + textById.get(product.getProductId()))
                .collect(Collectors.joining("\n---\n"));
    }

    private RecommendationResponse toResponse(String message, List<ProductPick> picks,
            List<ProductEntity> candidates, Long memberId) {
        // 후보 중에 맞는 게 하나도 없을 때
        if (picks.isEmpty()) {
            return RecommendationResponse.empty(message);
        }

        Map<Long, ProductEntity> productById = candidates.stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity()));

        List<ProductEntity> products = picks.stream().map(pick -> productById.get(pick.productId())).toList();
        Map<Long, String> reasons = new LinkedHashMap<>();
        picks.forEach(pick -> reasons.put(pick.productId(), pick.reason()));

        return new RecommendationResponse(message, productService.toCards(products, memberId), reasons);
    }

    private RecommendationResponse searchResultOnly(List<ProductEntity> candidates, Long memberId) {
        List<ProductEntity> products = candidates.stream().limit(RESULT_SIZE).toList();
        return new RecommendationResponse("상품 " + products.size() + "개를 찾았어요.",
                productService.toCards(products, memberId), Map.of());
    }

    private void validate(String question) {
        if (question == null || question.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "question", "찾는 상품을 입력해 주세요.");
        }
        if (question.length() > MAX_QUESTION_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "question", MAX_QUESTION_LENGTH + "자까지 입력할 수 있습니다.");
        }
    }

    private QueryAnalysis analyze(String question) {
        try {
            return Objects.requireNonNull(queryAnalysisService.analysis(question), "분석 결과가 비어 있음");
        } catch (RuntimeException e) {
            log.error("질문 분석 실패", e);
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    private Map<Long, String> searchTexts(QueryAnalysis analysis) {
        try {
            Map<Long, String> textById = new LinkedHashMap<>(); // 넣은 순서(비슷한 순서)를 지킨다
            for (Document document : productSearchService.search(
                    analysis.searchQuery(), analysis.categoryFilter(), SEARCH_SIZE)) {
                Long productId = ((Number) document.getMetadata().get("productId")).longValue();
                textById.put(productId, document.getText());
            }
            return textById;
        } catch (RuntimeException e) {
            log.error("벡터 검색 실패", e);
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    private List<ProductEntity> findCandidates(List<Long> productIds, QueryAnalysis analysis) {
        Map<Long, ProductEntity> productById = productQueryRepository.findAllWithBrand(productIds).stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity()));

        return productIds.stream()
                .map(productById::get)
                .filter(Objects::nonNull)
                .filter(product -> ProductService.VISIBLE_STATUSES.contains(product.getSaleStatus()))
                .filter(product -> analysis.matchesPrice(product.getBasePrice()))
                .limit(CANDIDATE_SIZE)
                .toList();
    }
}
