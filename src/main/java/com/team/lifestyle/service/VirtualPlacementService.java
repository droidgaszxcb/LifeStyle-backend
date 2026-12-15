package com.team.lifestyle.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.VirtualPlacementOptionDto;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckDto;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckRequest;
import com.team.lifestyle.entity.FurnitureSpecEntity;
import com.team.lifestyle.enums.SizeCheckResult;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.FurnitureSpecRepository;
import com.team.lifestyle.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class VirtualPlacementService {

	private final ProductRepository productRepository;
	private final FurnitureSpecRepository furnitureSpecRepository;
	
	// 공간 한 변 최대 크기
	private static final BigDecimal MAX_SPACE_MM = new BigDecimal("100000");

	
	@Value("${app.image.base-url}")
	private String imageBaseUrl;

	@Transactional(readOnly = true)
	public List<VirtualPlacementOptionDto> getPlacementOptions() {

		List<VirtualPlacementOptionDto> options = productRepository.findPlacementOptions(imageBaseUrl);

		return options;
    }

	@Transactional(readOnly = true)
	public VirtualPlacementSizeCheckDto checkSize(VirtualPlacementSizeCheckRequest request) {
		
		validateSizeCheck(request);

		FurnitureSpecEntity spec = furnitureSpecRepository.findByProductOptionId(request.getOptionId()).orElse(null);

		if (spec == null) {
			return new VirtualPlacementSizeCheckDto(SizeCheckResult.UNKNOWN, null, null, null, null, null, null);
		}

		BigDecimal widthMargin = request.getSpaceWidth().subtract(spec.getWidthMm());
		BigDecimal depthMargin = request.getSpaceDepth().subtract(spec.getDepthMm());
		BigDecimal heightMargin = request.getSpaceHeight().subtract(spec.getHeightMm());


		boolean fits = widthMargin.signum() >= 0
				&& depthMargin.signum() >= 0
				&& heightMargin.signum() >= 0;

		return new VirtualPlacementSizeCheckDto(
				fits ? SizeCheckResult.FIT : SizeCheckResult.OVER,
				spec.getWidthMm(), 
				spec.getDepthMm(), 
				spec.getHeightMm(),
				widthMargin, 
				depthMargin, 
				heightMargin);
	}

	// 입력 검증
	private void validateSizeCheck(VirtualPlacementSizeCheckRequest request) {
		
		if (request.getOptionId() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "optionId", "가구 옵션을 선택해 주세요.");
		}
		checkSpace("spaceWidth", request.getSpaceWidth());
		checkSpace("spaceDepth", request.getSpaceDepth());
		checkSpace("spaceHeight", request.getSpaceHeight());
	}

	private void checkSpace(String field, BigDecimal value) {
		if (value == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, field, "공간 크기를 입력해 주세요.");
		}
		if (value.signum() <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, field, "0보다 커야 합니다.");
		}
		if (value.compareTo(MAX_SPACE_MM) > 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, field, "100,000mm 이하로 입력해 주세요.");
		}
	}

}
