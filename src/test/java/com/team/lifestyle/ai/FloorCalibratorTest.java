package com.team.lifestyle.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.OptionalDouble;

import org.junit.jupiter.api.Test;

import com.team.lifestyle.util.FloorCalibrator;
import com.team.lifestyle.util.FloorCalibrator.Calibration;
import com.team.lifestyle.util.FloorCalibrator.FloorPoint;
import com.team.lifestyle.util.FloorCalibrator.FloorPose;
import com.team.lifestyle.util.Vec3;

//바닥 보정 단위 테스트
//정답을 아는 가상 바닥 사각형을 사진 좌표로 투영한 뒤, 보정 결과가 정답과 같은지 확인
class FloorCalibratorTest {

	private static final double FOV = 67; // 가상 카메라의 가로 화각 (정답값)
	private static final double ASPECT = 0.75; // 4:3 가로 사진 (높이 / 너비)

	private final FloorCalibrator calibrator = new FloorCalibrator();

	// 보정에 쓰는 바닥 네 점의 정답 위치 (가로 2500mm, 깊이 1000mm 사각형)
	// 카메라 좌표의 바닥 모서리 (x 오른쪽, y 아래, z 앞). 바닥은 카메라보다 1300mm 아래
	private final List<Vec3> corners = List.of(new Vec3(-1250, 1300, 4000), // 뒤 왼쪽
			new Vec3(1250, 1300, 4000), // 뒤 오른쪽
			new Vec3(1250, 1300, 3000), // 앞 오른쪽
			new Vec3(-1250, 1300, 3000)); // 앞 왼쪽

	// 화각을 알 때 바닥 네 점으로 카메라 높이, 바닥 원점, 축 방향을 정확히 복원하는지 확인
	// 배율비 1, 직각 오차 0 = 입력한 가로·깊이 비율과 직사각형 모양이 그대로 맞는다는 뜻
	@Test
	void restoresFloorPose() {
		List<FloorPoint> points = corners.stream().map(this::project).toList();

		FloorPose pose = calibrator.estimatePose(points, 2500, 1000, ASPECT, FOV);

		assertEquals(1300, pose.cameraHeight(), 1.0);
		assertEquals(-1250, pose.origin().x(), 1.0);
		assertEquals(1300, pose.origin().y(), 1.0);
		assertEquals(4000, pose.origin().z(), 1.0);
		assertEquals(-1.0, pose.up().y(), 1e-6); // 위쪽 = 카메라 좌표의 -y
		assertEquals(-1.0, pose.depthAxis().z(), 1e-6); // 뒤 → 앞 = 카메라 쪽
		assertEquals(1.0, pose.scaleRatio(), 1e-6);
		assertEquals(0.0, pose.skew(), 1e-6);
	}

	// 가로·깊이를 바꿔 입력하면 배율비가 1에서 크게 벗어나는지 확인용
	@Test
	void detectsSwappedWidthAndDepth() {
		List<FloorPoint> points = corners.stream().map(this::project).toList();

		// 가로·깊이를 바꿔 입력
		FloorPose pose = calibrator.estimatePose(points, 1000, 2500, ASPECT, FOV);

		assertTrue(Math.abs(pose.scaleRatio() - 1) > 0.3);
	}

	// 카메라 좌표의 점 -> 사진 비율 좌표 (estimatePose 정규 좌표 변환의 역계산)
	private FloorPoint project(Vec3 p) {
		double tanHalf = Math.tan(Math.toRadians(FOV) / 2);
		// 원근 투영: 거리 z로 나눠 z = 1 평면 위의 좌표로 만듦
		double xn = p.x() / p.z();
		double yn = p.y() / p.z();

		// 정규 좌표를 사진 비율 좌표(0~1, 가운데 0.5)로 변환. 세로는 사진 비율(높이/너비)만큼 좁음
		return new FloorPoint(xn / (2 * tanHalf) + 0.5, yn / (2 * tanHalf * ASPECT) + 0.5);
	}

	// EXIF 화각이 없을 때 화각 탐색으로 정답 화각(67도)을 찾는지 확인
	@Test
	void findsFovWithoutExif() {
		List<FloorPoint> points = corners.stream().map(this::project).toList();

		Calibration c = calibrator.calibrate(points, 2500, 1000, ASPECT, OptionalDouble.empty());

		assertEquals(FOV, c.horizontalFovDeg(), 0.5);
		assertFalse(c.fovFromExif());
	}

	// EXIF 화각이 바닥 네 점과 맞으면 EXIF 값을 그대로 쓰는지 확인
	@Test
	void usesExifFovWhenConsistent() {
		List<FloorPoint> points = corners.stream().map(this::project).toList();

		Calibration c = calibrator.calibrate(points, 2500, 1000, ASPECT, OptionalDouble.of(FOV));

		assertTrue(c.fovFromExif());
	}

	// EXIF 화각이 틀리면(90도) 버리고 탐색으로 정답 화각을 찾는지 확인
	@Test
	void searchesWhenExifIsWrong() {
		List<FloorPoint> points = corners.stream().map(this::project).toList();

		Calibration c = calibrator.calibrate(points, 2500, 1000, ASPECT, OptionalDouble.of(90));

		assertFalse(c.fovFromExif());
		assertEquals(FOV, c.horizontalFovDeg(), 0.5);
	}

	// 가로·깊이를 바꿔 입력하면 보정 실패 처리하는지 확인
	@Test
	void rejectsSwappedWidthAndDepth() {
		List<FloorPoint> points = corners.stream().map(this::project).toList();

		assertThrows(IllegalArgumentException.class,
				() -> calibrator.calibrate(points, 1000, 2500, ASPECT, OptionalDouble.empty()));
	}

	// 네 점을 좌우가 뒤집힌 순서로 입력하면 보정 실패 처리하는지 확인
	@Test
	void rejectsMirroredOrder() {
		List<FloorPoint> p = corners.stream().map(this::project).toList();
		List<FloorPoint> mirrored = List.of(p.get(1), p.get(0), p.get(3), p.get(2));

		assertThrows(IllegalArgumentException.class,
				() -> calibrator.calibrate(mirrored, 2500, 1000, ASPECT, OptionalDouble.empty()));
	}
}
