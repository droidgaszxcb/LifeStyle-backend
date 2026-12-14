package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AiUsageDto;
import com.team.lifestyle.entity.AiUsageEntity;
import com.team.lifestyle.enums.AiFeatureType;
import com.team.lifestyle.enums.AiUsageStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AiUsageRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AiUsageService {

	private final AiUsageRepository aiUsageRepository;
	
	public void validateFittingAvailability(Long memberId) {
		
		long aiUsedCount = aiUsageRepository.getUsedCount(memberId, AiFeatureType.FITTING.name());
		
		if(aiUsedCount >= 5) {
			throw new BusinessException(ErrorCode.AI_USAGE_LIMIT_EXCEEDED);
		}
		
	}

	public Long createFittingUsage(AiUsageEntity usageEntity) {
		
		
		AiUsageEntity entity = aiUsageRepository.save(usageEntity);
		
		return entity.getAiUsageId();
	}

	@Transactional
	public boolean updateStatus(Long taskId, AiUsageStatus status) {
		
		Optional<AiUsageEntity> opt = aiUsageRepository.findById(taskId);

		AiUsageEntity entity = opt.get();
	    
		if (!isInProgress(entity.getRequestStatus())) {
		    return false;
		}
		
	    entity.setRequestStatus(status.name());
	    
	    if (status == AiUsageStatus.COMPLETED || status == AiUsageStatus.FAILED) {
	        entity.setFinishedAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
	    }
	    
	    return true;
	}

	@Transactional(readOnly = true)
	public AiUsageEntity getRequest(Long memberId, String requestKey, AiFeatureType featureType) {
	    AiUsageEntity usage = aiUsageRepository.findByRequestKeyAndEntryType(requestKey, "REQUEST")
	            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));

	    if (!featureType.name().equals(usage.getFeatureType())) {
	        throw new BusinessException(ErrorCode.NOT_FOUND);
	    }

	    if (!usage.getMemberId().equals(memberId)) {
	        throw new BusinessException(ErrorCode.FORBIDDEN);
	    }
	    
	    return usage;
	}
	
	
	
	@Transactional
	public void fail(Long taskId, String errorCode, String message) {
		
	    AiUsageEntity entity = aiUsageRepository.findById(taskId)
	            .orElseThrow(() -> new IllegalStateException("이용 기록을 찾을 수 없습니다: " + taskId));
	    
	    String status = entity.getRequestStatus();
	    
	    // 진행 상태만 실패 처리
	    if (!isInProgress(entity.getRequestStatus())) {
	        return;
	    }
	    
	    entity.setRequestStatus(AiUsageStatus.FAILED.name());
	    entity.setFinishedAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
	    entity.setQuotaCount((short) 0); // 차감 복구
	    entity.setErrorCode(errorCode);
	    entity.setErrorMessage(message == null ? null : message.substring(0, Math.min(message.length(), 500)));
	}
	
	private boolean isInProgress(String status) {
	    return AiUsageStatus.PENDING.name().equals(status) || AiUsageStatus.PROCESSING.name().equals(status);
	}
	
}
