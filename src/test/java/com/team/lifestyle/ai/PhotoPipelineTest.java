package com.team.lifestyle.ai;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.team.lifestyle.ai.DepthEstimationClient.DepthMap;
import com.team.lifestyle.util.FloorCalibrator;
import com.team.lifestyle.util.FloorCalibrator.Calibration;
import com.team.lifestyle.util.FloorCalibrator.DepthScale;
import com.team.lifestyle.util.FloorCalibrator.FloorPoint;
import com.team.lifestyle.util.FloorCalibrator.FloorPose;
import com.team.lifestyle.util.PhotoExif;
import com.team.lifestyle.util.Vec3;

//실제 사진으로 바닥 보정과 깊이 변환 전체를 실행하고 실측값과 비교하는 테스트
class PhotoPipelineTest {

	private static final Path MODEL = Path.of("C:/lifestyle/models/depth-anything-v2-small.onnx");
	private static final Path PHOTO = Path.of("C:/lifestyle/test/tile.jpg");

	// 바닥 기준 사각형 크기(mm): 타일 줄눈으로 만든 가로 500, 깊이 1000 사각형
	private static final double WIDTH_MM = 500;
	private static final double DEPTH_MM = 1000;

	// 바닥 기준 사각형의 사진 픽셀 좌표. 순서: 1. 뒤 왼쪽(벽 선 교점), 2. 뒤 오른쪽, 3. 앞 오른쪽, 4. 앞 왼쪽
	// private static final int[][] RECT = {{1659, 1475}, {2307, 1451}, {2364, 1642}, {1618, 1671}};
	private static final int[][] RECT = { { 1911, 1661 }, { 2364, 1642 }, { 2569, 2315 }, { 1907, 2340 } };

	// 거리 측정의 기준점 (기준 사각형의 3번 꼭짓점 = 앞 오른쪽)
	private static final int[] CHECK_BASE = { 2364, 1642 };

//    private static final int[][] CHECK_POINTS = {
//            {2448, 1916}, // A: 세로 줄눈 따라 한 칸 앞
//            {2569, 2315}, // B: 두 칸 앞
//            {2824, 1626}, // C: 가로 줄눈 따라 한 칸 오른쪽
//    };

	// 기준점에서 거리를 잴 점들
	private static final int[][] CHECK_POINTS = { { 2307, 1451 }, // 480
			{ 1618, 1671 }, // 820
			{ 2824, 1626 }, // 500
			{ 1913, 1468 }, // 뒤 벽 선 +왼쪽 세로 줄눈  √(500² + 480²) = 693
	};

	// CHECK_POINTS 각 점까지의 실측 거리(mm), 순서 동일
	// private static final double[] CHECK_MM = {500, 1000, 500};
	private static final double[] CHECK_MM = { 480, 820, 500, 693 };

	private final FloorCalibrator calibrator = new FloorCalibrator();
	private final PhotoExif photoExif = new PhotoExif();

	
	// 1. EXIF 화각 그대로, 2. 화각 탐색, 실제 처리 순서로 각각 보정한 결과를 출력하고,
    // 깊이 추정 후 바닥 평면 계산값과 깊이 지도 계산값을 실측 거리와 나란히 출력
	@Test
	void printTileMeasurements() throws Exception {
		assumeTrue(Files.exists(MODEL) && Files.exists(PHOTO), "모델 또는 사진 없음");

		// 사진 크기와 비율(높이/너비)
		BufferedImage photo = ImageIO.read(PHOTO.toFile());
		int pw = photo.getWidth();
		int ph = photo.getHeight();
		double aspect = (double) ph / pw;
		System.out.printf("사진 크기 %d x %d (그림판에서 본 크기와 같아야 함)%n", pw, ph);

		// 기준 사각형 픽셀 좌표 → 사진 비율 좌표
		List<FloorPoint> rect = Arrays.stream(RECT).map(p -> toRatio(p, pw, ph)).toList();

		// 1. EXIF 화각 그대로 계산한 결과
		OptionalDouble exifFov = photoExif.horizontalFov(PHOTO, pw, ph);
		System.out.println("EXIF 화각: " + exifFov);
		if (exifFov.isPresent()) {
			double fov = exifFov.getAsDouble();
			printPose("EXIF", fov, calibrator.estimatePose(rect, WIDTH_MM, DEPTH_MM, aspect, fov));
		}

		// 2. EXIF 없이 탐색한 결과
		Calibration searched = calibrator.calibrate(rect, WIDTH_MM, DEPTH_MM, aspect, OptionalDouble.empty());
		printPose("탐색", searched.horizontalFovDeg(), searched.pose());

		// 실제 처리 순서 (EXIF -> 탐색 -> 실패)
		Calibration cal = calibrator.calibrate(rect, WIDTH_MM, DEPTH_MM, aspect, exifFov);
		System.out.printf("최종 화각 %.1f (EXIF %s)%n", cal.horizontalFovDeg(), cal.fovFromExif());

		// 깊이 추정 ->  바닥 기준 a, b(상대 깊이를 mm로 바꾸는 배율과 보정값)
		OnnxDepthEstimationClient client = new OnnxDepthEstimationClient(MODEL.toString());
		DepthMap depth = client.estimate(photo);
		client.close();
		
		DepthScale scale = calibrator.fitDepthScale(depth, rect, cal.pose(), aspect, cal.horizontalFovDeg());
		System.out.println(scale);
		
		// 상대 깊이 지도 전체를 mm로 변환
		float[] mm = calibrator.toMetricDepth(depth, scale);
		
		// 기준점의 3D 위치를 두 방식으로 각각 계산
		Vec3 basePlane = floorPoint(CHECK_BASE, pw, ph, cal, aspect);	// 바닥 평면만 사용
		Vec3 baseDepth = depthPoint(CHECK_BASE, pw, ph, depth, mm, aspect, cal.horizontalFovDeg());	 // 깊이 지도 사용

		
		// 점마다 기준점까지의 거리를 두 방식으로 계산해 실측값과 비교
		// 바닥 평면 계산이 맞으면 바닥 보정이 정확하고, 깊이 지도 계산까지 맞으면 mm 변환도 정확
		System.out.println("실측 | 바닥평면 계산 | 깊이지도 계산");
		for (int i = 0; i < CHECK_POINTS.length; i++) {
			Vec3 plane = floorPoint(CHECK_POINTS[i], pw, ph, cal, aspect);
			Vec3 byDepth = depthPoint(CHECK_POINTS[i], pw, ph, depth, mm, aspect, cal.horizontalFovDeg());
			System.out.printf("%4.0f | %13.0f | %13.0f%n", CHECK_MM[i], plane.sub(basePlane).length(),
					byDepth.sub(baseDepth).length());
		}
	}
	
	// 보정 결과 한 줄 출력: 화각, 카메라 높이, 배율비(1에 가까울수록 좋음), 직각 오차(0에 가까울수록 좋음)
	private void printPose(String label, double fov, FloorPose pose) {
		System.out.printf("%s | 화각 %.1f | 카메라높이 %.0f | 배율비 %.3f | 직각오차 %.3f%n", label, fov, pose.cameraHeight(),
				pose.scaleRatio(), pose.skew());
	}

	
	// 사진 픽셀 좌표 → 사진 비율 좌표 (픽셀 중심 기준이라 0.5를 더함)
	private FloorPoint toRatio(int[] p, int w, int h) {
		return new FloorPoint((p[0] + 0.5) / w, (p[1] + 0.5) / h);
	}

	// 사진 점 -> 바닥 평면과 만나는 3D 점 (깊이 지도 없이 바닥 자세만 사용)
	private Vec3 floorPoint(int[] p, int pw, int ph, Calibration cal, double aspect) {
		double tanHalf = Math.tan(Math.toRadians(cal.horizontalFovDeg()) / 2);
		
		// 사진 점을 카메라에서 나가는 광선 방향으로 변환 (z = 1 기준)
		double[] n = calibrator.toNormalized((p[0] + 0.5) / pw, (p[1] + 0.5) / ph, aspect, tanHalf);
		
		Vec3 ray = new Vec3(n[0], n[1], 1);
		Vec3 up = cal.pose().up();
		
		// 광선과 바닥 평면의 교점: 바닥 위 모든 점은 up 방향 성분이 바닥 원점과 같다는 조건으로 광선 길이를 구함
		return ray.scale(up.dot(cal.pose().origin()) / up.dot(ray));
	}

	// 사진 점 -> mm 깊이 지도로 만든 3D 점
	private Vec3 depthPoint(int[] p, int pw, int ph, DepthMap depth, float[] mm, double aspect, double fov) {
		// 사진 비율 좌표 → 깊이 지도 픽셀 좌표 (깊이 지도는 사진보다 작음)
		double rx = (p[0] + 0.5) / pw;
		double ry = (p[1] + 0.5) / ph;
		int cx = (int) (rx * depth.width());
		int cy = (int) (ry * depth.height());
		
		// 주변 3×3 픽셀의 깊이를 모음 (깊이 지도 밖은 가장자리 픽셀로 대신함)
		List<Float> around = new ArrayList<>();
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				int x = Math.min(depth.width() - 1, Math.max(0, cx + dx));
				int y = Math.min(depth.height() - 1, Math.max(0, cy + dy));
				around.add(mm[y * depth.width() + x]);
			}
		}
		
		// 9개 중 가운데 값(중앙값) 사용: 경계 근처에서 튀는 값의 영향을 줄임
		Collections.sort(around);
		double z = around.get(4);
		
		// 광선 방향 × 깊이 = 카메라 좌표의 3D 점
		double[] n = calibrator.toNormalized(rx, ry, aspect, Math.tan(Math.toRadians(fov) / 2));
		
		return new Vec3(n[0] * z, n[1] * z, z);
	}
}
