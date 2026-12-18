package com.team.lifestyle.service;

import java.math.BigDecimal;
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
import com.team.lifestyle.repository.MemberRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AiUsageService {

	private final AiUsageRepository aiUsageRepository;
	private final MemberRepository memberRepository;

	private static final long VIRTUAL_TIMEOUT_SECONDS = 120;
	private static final int FITTING_DAILY_LIMIT = 5;
	private static final int PLACEMENT_DAILY_LIMIT = 3;

	public void validateAiAvailability(Long memberId, AiFeatureType aiFeatureType) {

		long aiUsedCount = aiUsageRepository.getUsedCount(memberId, aiFeatureType.name());
		long aiDailyLimit;

		switch (aiFeatureType) {
		case FITTING:
			aiDailyLimit = FITTING_DAILY_LIMIT;
			break;

		case FURNITURE_PLACEMENT:
			aiDailyLimit = PLACEMENT_DAILY_LIMIT;
			break;

		default:
			throw new BusinessException(ErrorCode.METHOD_NOT_ALLOWED);
			

		}

		if (aiUsedCount >= aiDailyLimit) {
			throw new BusinessException(ErrorCode.AI_USAGE_LIMIT_EXCEEDED);
		}
	}

	@Transactional
	public Long createPlacementUsage(AiUsageEntity usage) {
		return createVirtualUsage(usage, AiFeatureType.FURNITURE_PLACEMENT, PLACEMENT_DAILY_LIMIT);
	}
	
	@Transactional
	public Long createFittingUsage(AiUsageEntity usage) {
		return createVirtualUsage(usage, AiFeatureType.FITTING, FITTING_DAILY_LIMIT);
	}

	// ai 작업 상태 업데이트 메서드
	@Transactional
	public boolean updateStatus(Long taskId, AiUsageStatus status) {

		Optional<AiUsageEntity> opt = aiUsageRepository.findById(taskId);

		AiUsageEntity entity = opt.get();

		// 이미 완료됐거나 실패한 작업이면 종료
		if (!isInProgress(entity.getRequestStatus())) {
			return false;
		}

		entity.setRequestStatus(status.name());

		if (status == AiUsageStatus.COMPLETED || status == AiUsageStatus.FAILED) {
			entity.setFinishedAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
		}

		return true;
	}

	// 기존 피팅 로직에서 가구 배치 공통 사용
	// 이용 한도 저장 메서드
	private Long createVirtualUsage(AiUsageEntity usageEntity, AiFeatureType featureType, int dailyLimit) {
		Long memberId = usageEntity.getMemberId();

		// 1. db 락
		memberRepository.findByIdForUpdate(memberId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));

		// 2. 120초 지난 요청 정리
		LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
		aiUsageRepository.failTimedOutRequests(memberId, now.minusSeconds(VIRTUAL_TIMEOUT_SECONDS), now);

		// 3. 진행중인 피팅 확인
		if (aiUsageRepository.countInProgress(memberId) > 0) {
			throw new BusinessException(ErrorCode.AI_REQUEST_IN_PROGRESS);
		}
		
		// 4. 한도 확인
		if (aiUsageRepository.getUsedCount(memberId, featureType.name()) >= dailyLimit) {
			throw new BusinessException(ErrorCode.AI_USAGE_LIMIT_EXCEEDED);
		}
		
		// 5. 저장
		return aiUsageRepository.save(usageEntity).getAiUsageId();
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

	// ai 사용 작업 진행중인지 확인하는 메서드(처리 대기 및 진행 중이면 true)
	private boolean isInProgress(String status) {
		return AiUsageStatus.PENDING.name().equals(status) || AiUsageStatus.PROCESSING.name().equals(status);
	}

	@Transactional
	public void saveCall(Long requestUsageId, LocalDateTime callStartedAt, Long inputTokens, Long outputTokens,
			AiUsageStatus status, String errorCode, String errorMessage) {

		AiUsageEntity request = aiUsageRepository.findById(requestUsageId)
				.orElseThrow(() -> new IllegalStateException("이용 기록을 찾을 수 없습니다: " + requestUsageId));

		AiUsageEntity call = AiUsageEntity.builder().memberId(request.getMemberId())
				.featureType(request.getFeatureType()).requestKey(request.getRequestKey())
				.modelName(request.getModelName()).entryType("CALL").attemptNo(1).quotaCount((short) 0) // 한도는 REQUEST 행
				.requestStatus(status.name()).requestedAt(callStartedAt) // 호출 시작 시각
				.finishedAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")))
				.inputTokens(inputTokens == null ? null : BigDecimal.valueOf(inputTokens))
				.outputTokens(outputTokens == null ? null : BigDecimal.valueOf(outputTokens)).errorCode(errorCode)
				.errorMessage(
						errorMessage == null ? null : errorMessage.substring(0, Math.min(errorMessage.length(), 500)))
				.build();

		aiUsageRepository.save(call);
	}

}
