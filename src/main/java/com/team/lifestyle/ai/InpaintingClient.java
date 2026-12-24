package com.team.lifestyle.ai;

import java.awt.image.BufferedImage;

//7. 복원 이미지: 사진의 지정한 곳을 주변에 맞게 채우는 모델
public interface InpaintingClient {

	// 한 번에 처리할 수 있는 가로·세로 최대 크기 (픽셀)
	int maxSize();

	// image: 가로 세로가 maxSize 이하인 사진
	// mask: image와 같은 크기, 행 순서(index = y * width + x), true = 채울 곳
	// 반환: image와 같은 크기의 채운 이미지
	BufferedImage inpaint(BufferedImage image, boolean[] mask);
}
