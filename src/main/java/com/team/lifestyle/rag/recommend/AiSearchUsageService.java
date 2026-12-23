package com.team.lifestyle.rag.recommend;

import com.team.lifestyle.entity.AiUsageEntity;
import com.team.lifestyle.enums.AiFeatureType;
import com.team.lifestyle.enums.AiUsageStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.repository.AiUsageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

// AI 검색 한 번을 tblAiUsage에 한 줄로 남긴다 (관리자 통계가 이 표를 읽음)
// 손님이 쓴 질문은 개인정보가 들어 있을 수 있어서 남기지 않는다
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSearchUsageService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final AiUsageRepository aiUsageRepository;

    @Value("${spring.ai.google.genai.chat.model}")
    private String modelName;

    public LocalDateTime now() {
        return LocalDateTime.now(SEOUL);
    }

    // error가 null이면 성공. 기록에 실패해도 검색 결과는 손님에게 나가야 하므로 오류를 밖으로 던지지 않는다
    public void save(Long memberId, LocalDateTime startedAt, RuntimeException error) {
        try {
            aiUsageRepository.save(AiUsageEntity.builder()
                    .memberId(memberId)
                    .featureType(AiFeatureType.AI_SEARCH.name())
                    .modelName(modelName)
                    .requestKey(UUID.randomUUID().toString())
                    .entryType("REQUEST")
                    .attemptNo(0)
                    .quotaCount((short) 0) // 이용 횟수 제한이 없어서 0
                    .requestStatus(error == null ? AiUsageStatus.COMPLETED.name() : AiUsageStatus.FAILED.name())
                    .errorCode(errorCode(error))
                    .requestedAt(startedAt)
                    .finishedAt(now())
                    .build());
        } catch (RuntimeException e) {
            log.warn("AI 검색 이용 기록 저장 실패", e);
        }
    }

    private String errorCode(RuntimeException error) {
        if (error == null) {
            return null;
        }
        return error instanceof BusinessException e ? e.getErrorCode().name() : error.getClass().getSimpleName();
    }
}
