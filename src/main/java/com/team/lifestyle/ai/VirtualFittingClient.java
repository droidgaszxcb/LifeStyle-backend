package com.team.lifestyle.ai;

import java.nio.file.Path;
import java.util.List;

import org.springframework.ai.image.ImageResponse;

import com.team.lifestyle.dto.VirtualFittingInfoDto;


// 가상 피팅 모델 클라이언트 공통 인터페이스
public interface VirtualFittingClient {

	// 이미지 생성 결과 (이미지 + 토큰 사용량)
    record FittingResult(byte[] image, Long inputTokens, Long outputTokens) {}
	
	//인물 이미지와 의류 정보 요청을 바탕으로 가상 피팅 이미지 생성
    FittingResult generate(Path personImagePath, List<VirtualFittingInfoDto> items);
}
