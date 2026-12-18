package com.team.lifestyle.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.image.ImageResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.team.lifestyle.ai.VirtualFittingClient;
import com.team.lifestyle.ai.VirtualFittingClient.FittingResult;
import com.team.lifestyle.dto.AiUsageDto;
import com.team.lifestyle.dto.FittingProductDto;
import com.team.lifestyle.dto.VirtualFittingInfoDto;
import com.team.lifestyle.dto.VirtualFittingRequest;
import com.team.lifestyle.dto.VirtualFittingStatusDto;
import com.team.lifestyle.entity.AiUsageEntity;
import com.team.lifestyle.enums.AiFeatureType;
import com.team.lifestyle.enums.AiUsageStatus;
import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class VirtualFittingService {

	private static final Set<String> SUPPORTED_FITTING_SLOTS = Set.of("TOP", "BOTTOM", "OUTERWEAR", "SHOES");
	private static final long MAX_PERSON_IMAGE_BYTES = 10L * 1024 * 1024;
	private static final Map<String, String> IMAGE_MIME_TYPES = Map.of("jpg", "image/jpeg", "jpeg", "image/jpeg", "png",
			"image/png", "webp", "image/webp");

	// 인물 이미지 임시 저장소
	@Value("${app.fitting.temp-dir}")
	private Path fittingTempDir;

	@Value("${app.ai.openai.image-model}")
	private String imageModelName;

	// 로그 기록용
	private static final Logger log = LoggerFactory.getLogger(VirtualFittingService.class);

	private final VirtualFittingClient client;
	private final AiUsageService aiUsageService;
	private final ProductService productService;
	private final TaskExecutor fittingExecutor;
	private final ProductRepository productRepository;

	public VirtualFittingStatusDto createFittingTask(Long memberId, VirtualFittingRequest request) {

		// 1. 이용 한도 검증
		aiUsageService.validateAiAvailability(memberId, AiFeatureType.FITTING);

		// 2. 상품 조회 및 검증
		List<VirtualFittingInfoDto> items = getValidatedFittingItems(request.getOptionIds());

		String requestKey = UUID.randomUUID().toString();

		// 3. 인물 사진 검증 후 비공개 임시 저장
		Path personImagePath = saveValidatedPersonImage(request.getPersonImage(), requestKey);

		// 4. 이용 기록 저장
		// 매개변수로 aiusage 테이블에 저장할 데이터 entity 로 담아서 보내야할듯. 보내고 나서 id값 가져오기

		AiUsageEntity usage = AiUsageEntity.builder()
								.memberId(memberId)
								.featureType(AiFeatureType.FITTING.name())
								.requestKey(requestKey)
								.entryType("REQUEST")
								.attemptNo(0)
								.requestStatus(AiUsageStatus.PENDING.name())
								.quotaCount((short) 1)
								.requestedAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")))
								.modelName(imageModelName)
								.build();

		Long taskId;
		
	    try {
	        taskId = aiUsageService.createFittingUsage(usage);
	    } catch (RuntimeException e) {
	        deleteTempFiles(requestKey);   // 접수 실패 → 저장한 사진 삭제
	        throw e;
	    }
		
		// 5. 가상 피팅 진행
		fittingExecutor.execute(() -> runFittingTask(taskId, requestKey, personImagePath, items));

		// 6. 접수 상태 반환
		VirtualFittingStatusDto response = new VirtualFittingStatusDto();
		response.setRequestKey(requestKey);
		response.setStatus(usage.getRequestStatus());

		return response;
	}

	public VirtualFittingStatusDto getStatus(Long memberId, String requestKey) {

		// 요청 행 조회
		AiUsageEntity usage = aiUsageService.getRequest(memberId, requestKey, AiFeatureType.FITTING);

		boolean inProgress = AiUsageStatus.PENDING.name().equals(usage.getRequestStatus())
				|| AiUsageStatus.PROCESSING.name().equals(usage.getRequestStatus());

		VirtualFittingStatusDto response = new VirtualFittingStatusDto();

		response.setRequestKey(usage.getRequestKey());

		if (inProgress
				&& usage.getRequestedAt().plusSeconds(120).isBefore(LocalDateTime.now(ZoneId.of("Asia/Seoul")))) {

			aiUsageService.fail(usage.getAiUsageId(), "TIMEOUT", "120초 안에 처리되지 않았습니다.");

			response.setStatus(AiUsageStatus.FAILED.name());

			return response; // requestKey는 앞에서 이미 넣어 둠
		}

		response.setStatus(usage.getRequestStatus());

		if (AiUsageStatus.COMPLETED.name().equals(usage.getRequestStatus())) {
			response.setImageUrl("/api/fittings/" + requestKey + "/result");
		}

		return response;
	}

	private Path saveValidatedPersonImage(MultipartFile file, String requestKey) {

		// 1. 이미지 존재 및 용량 확인
		if (file == null || file.isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "personImage", "인물 사진을 첨부해 주세요.");
		}

		if (file.getSize() > MAX_PERSON_IMAGE_BYTES) {
			throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
		}

		// 2. 확장자 확인
		String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());

		if (extension == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "personImage", "사진 파일에 확장자가 필요합니다.");
		}

		extension = extension.toLowerCase(Locale.ROOT);
		String expectedMime = IMAGE_MIME_TYPES.get(extension);

		if (expectedMime == null || !expectedMime.equalsIgnoreCase(file.getContentType())) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "personImage",
					"JPG, JPEG, PNG, WEBP 형식의 사진을 첨부해 주세요.");
		}

		// 3. 파일 임시 저장
		try {
			Files.createDirectories(fittingTempDir);
			Path savedPath = fittingTempDir.resolve("person-" + requestKey + "." + extension);

			try (InputStream input = file.getInputStream()) {
				Files.copy(input, savedPath); // REPLACE_EXISTING 없음 → 같은 이름이 있으면 예외
			} catch (IOException e) {
				Files.deleteIfExists(savedPath);
				throw e;
			}

			return savedPath;
		} catch (IOException e) {
			throw new UncheckedIOException("인물 사진을 임시 저장하지 못했습니다.", e);
		}

	}

	private List<VirtualFittingInfoDto> getValidatedFittingItems(List<Long> optionIds) {
		// 2. 상품 조회 및 검증

		// 옵션id 검증
		if (optionIds == null || optionIds.isEmpty()) {
			throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
		}

		// 조회
		List<VirtualFittingInfoDto> list = productRepository.getVirtualFittingInfo(optionIds);

		// 조회 결과 검증
		// id 검증용
		Set<Long> foundOptionIds = new HashSet<>();
		// 슬롯 검증용
		Set<String> selectedSlots = new HashSet<>();

		for (VirtualFittingInfoDto item : list) {
			if (!foundOptionIds.add(item.getOptionId())) {
				// 같은 옵션의 피팅 이미지가 여러 건 조회된 경우
				throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
			}
		}

		for (Long optionId : optionIds) {
			if (!foundOptionIds.contains(optionId)) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "optionIds",
						"피팅할 수 없는 상품 옵션입니다. 옵션 번호: " + optionId);
			}
		}

		for (VirtualFittingInfoDto item : list) {
			String slot = item.getFittingSlot();

			if (slot == null || !SUPPORTED_FITTING_SLOTS.contains(slot)) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "optionIds",
						"가상 피팅을 지원하지 않는 상품 분류입니다. 옵션 번호: " + item.getOptionId());
			}

			if (!selectedSlots.add(slot)) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "optionIds",
						"같은 착용 분류는 하나만 선택할 수 있습니다. 중복 분류: " + slot);
			}
		}

		return list;
	}

	private void runFittingTask(Long taskId, String requestKey, Path personImagePath, List<VirtualFittingInfoDto> items) {

		try {
			// 작업 상태 PROCESSING 변경
			if (!aiUsageService.updateStatus(taskId, AiUsageStatus.PROCESSING)) {
				deleteTempFiles(taskId, requestKey);
				return;
			}

	        // 이미지 생성 전(호출 시작 시각 기록)
	        LocalDateTime callStartedAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
	        FittingResult result;

	        try {
	        	// 이미지 생성 시작
	            result = client.generate(personImagePath, items);
	        } catch (RuntimeException e) {
	            recordCall(taskId, callStartedAt, null, AiUsageStatus.FAILED, e);   // 실패한 호출 기록
	            throw e;
	        }
	        
	        recordCall(taskId, callStartedAt, result, AiUsageStatus.COMPLETED, null);   // 성공한 호출 기록
	        
			// 결과 이미지 검증하고 임시 저장
			saveResultImage(taskId, result.image());

			// 작업 상태 COMPLETED 변경
			if (!aiUsageService.updateStatus(taskId, AiUsageStatus.COMPLETED)) {
				deleteTempFiles(taskId, requestKey);
			}

		} catch (Exception e) {
			log.error("가상 피팅 처리 실패. aiUsageId={}", taskId, e);
			aiUsageService.fail(taskId, "runFittingTask: " + e.getClass().getSimpleName(), e.getMessage());
			deleteTempFiles(taskId, requestKey);
		}
	}

	// AiUsage CALL 행 기록
	private void recordCall(Long taskId, 
				LocalDateTime callStartedAt, 
				FittingResult result,
				AiUsageStatus status, 
				Exception error) {
	    try {
	        aiUsageService.saveCall(taskId, 
	        		callStartedAt,												//requestedAt
	                result == null ? null : result.inputTokens(),				//input token
	                result == null ? null : result.outputTokens(),				//output token
	                status,
	                error == null ? null : error.getClass().getSimpleName(),	//error code
	                error == null ? null : error.getMessage());					//error message
	    } catch (Exception e) {
	        log.warn("AI 호출 기록 저장 실패. aiUsageId={}", taskId, e);
	    }
	}
	
	private void saveResultImage(Long taskId, byte[] result) {

		if (result == null || result.length == 0) {
			throw new IllegalStateException("결과 이미지가 비어 있습니다.");
		}

		try {
			Files.createDirectories(fittingTempDir);

			Path temp = Files.createTempFile(fittingTempDir, "result-", ".tmp");
			try {
				Files.write(temp, result);
				Files.move(temp, fittingTempDir.resolve("result-" + taskId + ".png"),
						StandardCopyOption.REPLACE_EXISTING, // 덮어쓰기 옵션
						StandardCopyOption.ATOMIC_MOVE); // 처리 완전히 끝난 후 파일 생성
			} catch (IOException e) {
				Files.deleteIfExists(temp);
				throw e;
			}
		} catch (IOException e) {
			throw new UncheckedIOException("결과 이미지를 저장하지 못했습니다.", e);
		}

	}

	public byte[] getResult(Long memberId, String requestKey) {

		AiUsageEntity usage = aiUsageService.getRequest(memberId, requestKey, AiFeatureType.FITTING);

		if (!AiUsageStatus.COMPLETED.name().equals(usage.getRequestStatus())) {
			throw new BusinessException(ErrorCode.FITTING_RESULT_NOT_READY);
		}

		byte[] image;

		try {
			image = Files.readAllBytes(resultPath(usage.getAiUsageId()));
		} catch (NoSuchFileException e) {
			throw new BusinessException(ErrorCode.AI_RESULT_GONE);
		} catch (IOException e) {
			throw new UncheckedIOException("결과 이미지를 읽지 못했습니다.", e);
		}

		deleteTempFiles(usage.getAiUsageId(), requestKey);

		return image;
	}
	
	// 임시 파일 삭제(사용자 전신 이미지)
	private void deleteTempFiles(String requestKey) {
	    try (DirectoryStream<Path> files =
	                 Files.newDirectoryStream(fittingTempDir, "person-" + requestKey + ".*")) {
	        for (Path file : files) {
	            Files.deleteIfExists(file);
	        }
	    } catch (IOException e) {
	        log.warn("가상 피팅 인물 사진 삭제 실패. requestKey={}", requestKey, e);
	    }
	}
	
	// 임시 파일 삭제(사용자 전신 이미지 + 가상 피팅 결과 이미지)
	private void deleteTempFiles(Long aiUsageId, String requestKey) {
	    try {
	        Files.deleteIfExists(resultPath(aiUsageId));
	    } catch (IOException e) {
	        log.warn("가상 피팅 결과 파일 삭제 실패. aiUsageId={}", aiUsageId, e);
	    }
	    deleteTempFiles(requestKey);
	}

	private Path resultPath(Long aiUsageId) {
		return fittingTempDir.resolve("result-" + aiUsageId + ".png");
	}

	@Transactional(readOnly = true)
	public List<FittingProductDto> getFittingProducts() {

		List<String> statuses = ProductService.VISIBLE_STATUSES.stream()
				.map(enums -> enums.name())
				.toList();

		List<FittingProductDto> products = productRepository.findFittingProducts(statuses, SUPPORTED_FITTING_SLOTS);

		// 대표 이미지 주소 조회
		Map<Long, String> imageUrls = productService.findMainImageUrls(
				products.stream().map(dto -> dto.getProductId()).toList());
		
		// 대표 이미지 매핑
		products.forEach(dto -> dto.setMainImageUrl(imageUrls.get(dto.getProductId())));

		return products;
	}

}
