package com.team.lifestyle.ai;

import java.awt.image.BufferedImage;

public interface DepthEstimationClient {

	// 깊이 추정 결과
	// values는 행 순서(index = y * width + x), 값이 클수록 가까움 (상대값)
    record DepthMap(int width, int height, float[] values) {}

    DepthMap estimate(BufferedImage image);
}
