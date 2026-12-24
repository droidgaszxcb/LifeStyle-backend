package com.team.lifestyle.dto;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.web.multipart.MultipartFile;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VirtualPlacementRequest {
	private MultipartFile roomImage;
	private Long optionId;
	private BigDecimal spaceWidth;
	private BigDecimal spaceDepth;
	private BigDecimal spaceHeight;
	// 바닥 네 점의 사진 비율 좌표(0~1) 8개
	// 순서: 뒤 왼쪽(x, y), 뒤 오른쪽(x, y), 앞 오른쪽(x, y), 앞 왼쪽(x, y)
	private List<Double> floorPoints;
}
