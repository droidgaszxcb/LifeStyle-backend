package com.team.lifestyle.rag.recommend;

import com.team.lifestyle.entity.AiUsageEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AiUsageRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.service.ProductService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// AI 검색을 하면 이용 기록이 남는지 확인. 가짜 DB와 가짜 Gemini라서 언제든 돌릴 수 있다
class AiSearchUsageServiceTest {

    private final AiUsageRepository usageRepository = mock(AiUsageRepository.class);
    private final QueryAnalysisService analysisService = mock(QueryAnalysisService.class);
    private final RecommendationService service = new RecommendationService(analysisService,
            mock(ProductSearchService.class), mock(ProductSelectionService.class), mock(ProductQueryRepository.class),
            mock(ProductService.class), new AiSearchUsageService(usageRepository));

    private AiUsageEntity savedUsage() {
        ArgumentCaptor<AiUsageEntity> usage = ArgumentCaptor.forClass(AiUsageEntity.class);
        verify(usageRepository).save(usage.capture());
        return usage.getValue();
    }

    @Test
    @DisplayName("성공하면 COMPLETED로 남긴다")
    void success() {
        when(analysisService.analysis("구두")).thenReturn(new QueryAnalysis(false, "전체", "", null, null));

        service.recommend("구두", 7L);

        AiUsageEntity usage = savedUsage();
        assertEquals("AI_SEARCH", usage.getFeatureType());
        assertEquals("REQUEST", usage.getEntryType());
        assertEquals("COMPLETED", usage.getRequestStatus());
        assertEquals(7L, usage.getMemberId());
        assertNull(usage.getErrorCode());
        assertNotNull(usage.getFinishedAt());
    }

    @Test
    @DisplayName("Gemini가 실패하면 FAILED로 남기고 손님에게는 503")
    void failure() {
        when(analysisService.analysis("셔츠")).thenThrow(new RuntimeException("timeout"));

        BusinessException e = assertThrows(BusinessException.class, () -> service.recommend("셔츠", 7L));

        assertEquals(ErrorCode.AI_SERVICE_UNAVAILABLE, e.getErrorCode());
        assertEquals("FAILED", savedUsage().getRequestStatus());
    }

    @Test
    @DisplayName("기록 저장이 실패해도 검색 결과는 나간다")
    void recordFailureDoesNotBreakSearch() {
        when(analysisService.analysis("구두")).thenReturn(new QueryAnalysis(false, "전체", "", null, null));
        when(usageRepository.save(any())).thenThrow(new RuntimeException("DB 오류"));

        assertNotNull(service.recommend("구두", 7L).message());
    }

    @Test
    @DisplayName("빈 문장은 AI를 부르지 않았으므로 기록하지 않는다")
    void blankQuestion() {
        assertThrows(BusinessException.class, () -> service.recommend(" ", 7L));
        verifyNoInteractions(usageRepository);
    }
}
