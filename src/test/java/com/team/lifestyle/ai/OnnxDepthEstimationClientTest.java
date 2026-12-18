package com.team.lifestyle.ai;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.team.lifestyle.ai.DepthEstimationClient.DepthMap;

//실제 방 사진으로 깊이 추정을 실행해 처리 시간과 결과 이미지를 확인하는 테스트
class OnnxDepthEstimationClientTest {

	private static final Path MODEL = Path.of("C:/lifestyle/models/depth-anything-v2-small.onnx");
	private static final Path ROOM = Path.of("C:/lifestyle/test/room.jpg");
	private static final Path OUT = Path.of("C:/lifestyle/test/room-depth.png");

	// 이미지 깊이 탐색 테스트
	// 방 사진 깊이를 추정해 처리 시간을 출력하고 깊이 지도를 흑백 PNG로 저장
	@Test
	void saveDepthImage() throws Exception {
		assumeTrue(Files.exists(MODEL) && Files.exists(ROOM), "모델 또는 방 사진 없음");

		OnnxDepthEstimationClient client = new OnnxDepthEstimationClient(MODEL.toString());
		BufferedImage room = ImageIO.read(ROOM.toFile());

		// 같은 사진을 두 번 추정해서 모델 준비 시간과 순수 추론 시간을 나눠 측정
		long t1 = System.currentTimeMillis();
		client.estimate(room); // 첫 호출: 모델 로딩 포함
		long t2 = System.currentTimeMillis();
		DepthMap depth = client.estimate(room); // 두 번째: 추론만
		long t3 = System.currentTimeMillis();

		System.out.printf("첫 호출 %dms, 두 번째 %dms, 크기 %dx%d%n", t2 - t1, t3 - t2, depth.width(), depth.height());

		// 1. 깊이 값의 최대 최소 찾기
		// 최소~최대를 0~255로 바꿔 흑백 이미지로 저장 (밝을수록 가까움)
		float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;

		for (float v : depth.values()) {
			min = Math.min(min, v);
			max = Math.max(max, v);
		}

		// 2. 픽셀마다 깊이 값을 0~255 밝기로 바꿔 기록
		// Depth Anything 출력은 가까울수록 값이 커서 가까운 곳이 밝게 나옴
		BufferedImage gray = new BufferedImage(depth.width(), depth.height(), BufferedImage.TYPE_BYTE_GRAY);

		for (int y = 0; y < depth.height(); y++) {
			for (int x = 0; x < depth.width(); x++) {
				float v = depth.values()[y * depth.width() + x];
				gray.getRaster().setSample(x, y, 0, Math.round((v - min) / (max - min) * 255));
			}
		}
		
		// 3. PNG 저장 후 모델 세션 종료
		ImageIO.write(gray, "png", OUT.toFile());
		client.close();
	}

}
