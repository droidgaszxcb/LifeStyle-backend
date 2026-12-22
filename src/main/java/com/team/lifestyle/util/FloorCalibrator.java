package com.team.lifestyle.util;

import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

import org.springframework.stereotype.Component;
import com.team.lifestyle.ai.DepthEstimationClient.DepthMap;

@Component
public class FloorCalibrator {

	// 화각 탐색 범위: 2배 망원 ~ 0.5배 광각
	private static final double MIN_FOV_DEG = 35;
	private static final double MAX_FOV_DEG = 110;
	private static final double FOV_STEP_DEG = 0.5;

	// 정상 판정 기준
	private static final double MAX_SCALE_RATIO = 1.25; // 배율비 0.8 ~ 1.25
	private static final double MAX_SKEW = 0.15;
	private static final double MIN_CAMERA_HEIGHT_MM = 300;
	private static final double MAX_CAMERA_HEIGHT_MM = 2500;

	private static final String ORDER_MESSAGE = "바닥 점 순서가 맞지 않습니다. ① 뒤 왼쪽, ② 뒤 오른쪽, ③ 앞 오른쪽, ④ 앞 왼쪽 순서로 찍어 주세요.";
	private static final String SIZE_MESSAGE = "입력한 가로·깊이와 사진 속 공간 모양이 맞지 않습니다. 가로·깊이 값과 점 위치를 확인해 주세요.";
	private static final String HEIGHT_MESSAGE = "카메라 위치를 계산할 수 없습니다. 점 위치를 확인하거나 사진을 다시 찍어 주세요.";
	private static final String SHAPE_MESSAGE = "사진에서 바닥 모양을 계산할 수 없습니다. 배치 공간 바닥이 잘 보이게 다시 찍어 주세요.";

	private static final int MIN_SAMPLES = 200; // a, b 계산에 필요한 최소 픽셀 수
	private static final float MIN_DEPTH_MM = 100f; // 깊이 하한
	private static final float MAX_DEPTH_MM = 20000f; // 깊이 상한 (20m)

	// 화각 결정 결과(가로 화각, EXIF(메타데이터) 화각 사용 여부, 카메라 위치 및 각도 정보)
	public record Calibration(double horizontalFovDeg, boolean fovFromExif, FloorPose pose) {
	}

	// 깊이 변환 값: 거리(mm) = 1000 × a / (d − b)
	public record DepthScale(double a, double b, int samples, // 계산에 쓴 바닥 픽셀 수
			double rmsErrorMm // 바닥 픽셀에서 변환 깊이와 바닥 평면 깊이의 평균 차이(mm)
	) {
	}

	// 사용자가 입력한 사진 위 점 (사진 크기 대비 비율 0~1)
	// 순서: 뒤 왼쪽(x, y), 뒤 오른쪽(x, y), 앞 오른쪽(x, y), 앞 왼쪽(x, y)
	public record FloorPoint(double x, double y) {
	}

	// 카메라 기준 바닥 자세. 좌표계: x 오른쪽, y 아래, z 앞(카메라가 보는 방향), 위치 단위 mm
	public record FloorPose(Vec3 origin, // 카메라(0,0,0) 기준 뒤 왼쪽 모서리 위치 좌표
			Vec3 widthAxis, // 뒤 왼쪽 -> 뒤 오른쪽 방향 단위 벡터
			Vec3 depthAxis, // 뒤 왼쪽 -> 앞 왼쪽 방향 단위 벡터 (widthAxis(가로축)과 직각이 되게 보정)
			Vec3 up, // 바닥에서 위쪽 방향 단위 벡터
			double cameraHeight, // 카메라가 바닥에서 떨어진 높이(mm). 음수면 점 순서가 뒤집힘
			double scaleRatio, // 가로축 배율 ÷ 깊이축 배율. 1에 가까울수록 정상
			double skew // 두 축이 직각에서 벗어난 정도(보정 전 두 축 사이의 cos절댓값). 0에 가까울수록 정상
	) { }

	// 사진 비율 좌표 -> 카메라 정규 좌표 (깊이 1인 평면 위의 x, y)
	// aspect = 원본 사진 높이 / 너비
	public double[] toNormalized(double ratioX, double ratioY, double aspect, double tanHalfFov) {
		double x = (ratioX - 0.5) * 2 * tanHalfFov;
		double y = (ratioY - 0.5) * 2 * tanHalfFov * aspect;
		return new double[] { x, y };
	}

	// 카메라 기준 바닥 자세 값 계산 메서드
	public FloorPose estimatePose(List<FloorPoint> points, double widthMm, double depthMm, double aspect,
			double horizontalFovDeg) {
		
		if (points == null || points.size() != 4) {
			throw new IllegalArgumentException("바닥 점은 4개여야 합니다.");
		}
		
		double tanHalf = Math.tan(Math.toRadians(horizontalFovDeg) / 2);

		// 계산 안정성을 위해 m 단위로 계산하고 마지막에 mm로 바꿈
		double w = widthMm / 1000.0;
		double d = depthMm / 1000.0;
		double[][] world = { { 0, 0 }, { w, 0 }, { w, d }, { 0, d } };

		// 호모그래피 공식: 한 평면을 다른 시점(카메라)에서 바라봤을 때, 모양이 어떻게 찌그러지고 기울어지는지를 수학적으로 연결해 주는 3×3 변환 공식
		double[] h = solveHomography(world, points, aspect, tanHalf);
		Vec3 h1 = new Vec3(h[0], h[3], h[6]); // 1열: 가로 방향
		Vec3 h2 = new Vec3(h[1], h[4], h[7]); // 2열: 깊이 방향
		Vec3 h3 = new Vec3(h[2], h[5], 1.0); // 3열: 원점(뒤 왼쪽) 위치

		// 2) 분해: 가로·깊이 축은 실제로 길이 1이어야 하므로, 두 열 길이의 평균으로 배율을 맞춘다
		double n1 = h1.length();
		double n2 = h2.length();
		double lambda = 2.0 / (n1 + n2);

		Vec3 origin = h3.scale(lambda);
		Vec3 r1 = h1.normalize();
		Vec3 r2 = h2.sub(r1.scale(r1.dot(h2))).normalize(); // r1과 정확히 직각이 되게 보정
		Vec3 r3 = r1.cross(r2); // 바닥에 수직 (카메라 좌표에서 아래쪽)

		// 3) 검증 값
		double cameraHeight = origin.dot(r3) * 1000; // 카메라에서 바닥 평면까지 거리
		double scaleRatio = n1 / n2;
		double skew = Math.abs(h1.dot(h2)) / (n1 * n2);

		return new FloorPose(origin.scale(1000), r1, r2, r3.scale(-1), cameraHeight, scaleRatio, skew);
	}

	// 점 4쌍으로 호모그래피 8개 값을 구한다 (h33 = 1로 고정)
	// 호모그래피: 한 평면을 다른 시점(카메라)에서 바라봤을 때, 모양이 어떻게 찌그러지고 기울어지는지를 수학적으로 연결해 주는 3×3 변환 공식
	private double[] solveHomography(double[][] world, List<FloorPoint> points, double aspect, double tanHalf) {
		double[][] a = new double[8][9]; // 식 8개, 마지막 열은 우변
		for (int i = 0; i < 4; i++) {
			double X = world[i][0];
			double Y = world[i][1];
			double[] n = toNormalized(points.get(i).x(), points.get(i).y(), aspect, tanHalf);
			double x = n[0];
			double y = n[1];
			a[2 * i] = new double[] { X, Y, 1, 0, 0, 0, -x * X, -x * Y, x };
			a[2 * i + 1] = new double[] { 0, 0, 0, X, Y, 1, -y * X, -y * Y, y };
		}
		return solveLinear(a);
	}

	// 가우스 소거법 (부분 피벗). a는 [n][n + 1] 확장 행렬
	private double[] solveLinear(double[][] a) {
		int n = a.length;
		for (int col = 0; col < n; col++) {
			int pivot = col;
			for (int r = col + 1; r < n; r++) {
				if (Math.abs(a[r][col]) > Math.abs(a[pivot][col])) {
					pivot = r;
				}
			}
			if (Math.abs(a[pivot][col]) < 1e-12) {
				throw new IllegalArgumentException("바닥 점 위치로 계산할 수 없습니다.");
			}
			double[] tmp = a[col];
			a[col] = a[pivot];
			a[pivot] = tmp;

			for (int r = col + 1; r < n; r++) {
				double f = a[r][col] / a[col][col];
				for (int c = col; c <= n; c++) {
					a[r][c] -= f * a[col][c];
				}
			}
		}
		double[] result = new double[n];
		for (int r = n - 1; r >= 0; r--) {
			double sum = a[r][n];
			for (int c = r + 1; c < n; c++) {
				sum -= a[r][c] * result[c];
			}
			result[r] = sum / a[r][r];
		}
		return result;
	}

	//깊이 모델의 상대값(d)을 mm 거리로 바꾸는 변환식 
	//거리(d) = 1000 * a / (d − b)의 a, b를 구하는 메서드
	public DepthScale fitDepthScale(DepthMap depth, List<FloorPoint> points, FloorPose pose, double aspect,
			double horizontalFovDeg) {
		
		double tanHalf = Math.tan(Math.toRadians(horizontalFovDeg) / 2);
		Path2D.Double area = toPolygon(points);

		// 바닥 평면: normal · P = planeDist
		Vec3 normal = pose.up();
		double planeDist = normal.dot(pose.origin());

		List<double[]> pairs = new ArrayList<>(); // {1/거리(1/m), 모델 값 d, 바닥 깊이(mm)}
		int w = depth.width();
		int h = depth.height();

		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				// 픽셀 중심의 사진 비율 좌표
				double rx = (x + 0.5) / w;
				double ry = (y + 0.5) / h;
				if (!area.contains(rx, ry)) {
					continue;
				}

				// 광선 방향과 바닥 평면이 만나는 깊이
				double[] n = toNormalized(rx, ry, aspect, tanHalf);
				
				Vec3 ray = new Vec3(n[0], n[1], 1);
				
				double denom = normal.dot(ray);
				
				if (Math.abs(denom) < 1e-9) {
					continue; // 광선이 바닥과 평행
				}
				
				double floorZ = planeDist / denom;
				
				if (floorZ <= 0) {
					continue; // 카메라 뒤쪽
				}

				pairs.add(new double[] { 1000.0 / floorZ, depth.values()[y * w + x], floorZ });
			}
		}

		if (pairs.size() < MIN_SAMPLES) {
			throw new IllegalArgumentException("배치 공간이 사진에서 너무 작습니다.");
		}

		// 최소제곱 직선: d = a × (1/거리) + b
		double meanX = 0;
		double meanY = 0;
		
		for (double[] p : pairs) {
			meanX += p[0];
			meanY += p[1];
		}
		
		meanX /= pairs.size();
		meanY /= pairs.size();

		double sxy = 0;
		double sxx = 0;
		
		for (double[] p : pairs) {
			double dx = p[0] - meanX;
			sxy += dx * (p[1] - meanY);
			sxx += dx * dx;
		}
		
		if (sxx < 1e-12) {
			throw new IllegalArgumentException("배치 공간의 앞뒤 거리 차이가 너무 작습니다.");
		}

		double a = sxy / sxx;
		double b = meanY - a * meanX;
		
		if (a <= 0) {
			// 가까울수록 d가 커야 하는데 반대로 나온 경우
			throw new IllegalArgumentException("깊이 추정 결과와 바닥 위치가 맞지 않습니다.");
		}

// 검증: 바닥 픽셀에서 변환한 깊이가 바닥 평면 깊이와 얼마나 다른가
		double sq = 0;
		
		for (double[] p : pairs) {
			double diff = p[1] - b;
			double z = diff > 0 ? 1000 * a / diff : MAX_DEPTH_MM;
			sq += (z - p[2]) * (z - p[2]);
		}
		
		double rmsErrorMm = Math.sqrt(sq / pairs.size());

		return new DepthScale(a, b, pairs.size(), rmsErrorMm);
	}

	// 깊이 지도 전체를 mm로 변환 (행 순서는 DepthMap과 같음)
	public float[] toMetricDepth(DepthMap depth, DepthScale scale) {
		float[] values = depth.values();
		float[] mm = new float[values.length];
		for (int i = 0; i < values.length; i++) {
			double diff = values[i] - scale.b();
			double z = diff > 0 ? 1000 * scale.a() / diff : MAX_DEPTH_MM; // 너무 멀면 상한
			mm[i] = (float) Math.min(MAX_DEPTH_MM, Math.max(MIN_DEPTH_MM, z));
		}
		return mm;
	}

	// 네 점(비율 좌표)을 잇는 사각형 영역
	private Path2D.Double toPolygon(List<FloorPoint> points) {
		Path2D.Double path = new Path2D.Double();
		path.moveTo(points.get(0).x(), points.get(0).y());
		for (int i = 1; i < points.size(); i++) {
			path.lineTo(points.get(i).x(), points.get(i).y());
		}
		path.closePath();
		return path;
	}
	
	
	// 가로 화각, EXIF(메타데이터) 화각 사용 여부, 카메라 위치 및 각도 정보 역산하는 메서드
	public Calibration calibrate(List<FloorPoint> points, double widthMm, double depthMm, double aspect,
			OptionalDouble exifFovDeg) {
		// 1) EXIF 화각으로 계산해서 정상이면 그대로 사용
		if (exifFovDeg.isPresent()) {
			double fov = exifFovDeg.getAsDouble();
			try {
				FloorPose pose = estimatePose(points, widthMm, depthMm, aspect, fov);
				// FloorPose 값 검증. null 이면 정상
				if (findProblem(pose) == null) {
					return new Calibration(fov, true, pose);
				}
			} catch (IllegalArgumentException e) {
				// 계산 불가 -> 아래 탐색으로 계산 후 반환
			}
			// 잘리거나 편집된 사진은 EXIF가 실제 화각과 다를 수 있어 탐색으로 한 번 더 시도
			// (EXIF가 이상하면 바로 실패시키려면 여기서 throw)
		}

		// 2) 배율비가 1에 가장 가까운 화각을 찾는다
		OptionalDouble found = searchFov(points, widthMm, depthMm, aspect);
		
		if (found.isEmpty()) {
			throw new IllegalArgumentException(ORDER_MESSAGE); // 모든 화각에서 카메라 높이가 음수
		}
		
		double fov = found.getAsDouble();
		FloorPose pose = estimatePose(points, widthMm, depthMm, aspect, fov);

		// 3) 그래도 이상하면 재입력·재촬영 안내
		String problem = (fov <= MIN_FOV_DEG || fov >= MAX_FOV_DEG) ? SIZE_MESSAGE : findProblem(pose);
		
		if (problem != null) {
			throw new IllegalArgumentException(problem);
		}
		
		return new Calibration(fov, false, pose);
	}

	// 화각 계산 메서드
	private OptionalDouble searchFov(List<FloorPoint> points, double widthMm, double depthMm, double aspect) {
		double bestFov = Double.NaN;
		double bestError = Double.MAX_VALUE;
		int steps = (int) Math.round((MAX_FOV_DEG - MIN_FOV_DEG) / FOV_STEP_DEG);
		for (int i = 0; i <= steps; i++) {
			double fov = MIN_FOV_DEG + i * FOV_STEP_DEG; // 0.5를 반복해 더하면 오차가 쌓이므로 곱해서 계산
			try {
				FloorPose pose = estimatePose(points, widthMm, depthMm, aspect, fov);
				if (pose.cameraHeight() <= 0) {
					continue; // 점 순서가 뒤집힌 해는 제외
				}
				double error = Math.abs(Math.log(pose.scaleRatio())); // 0.8과 1.25를 같은 거리로 본다
				if (error < bestError) {
					bestError = error;
					bestFov = fov;
				}
			} catch (IllegalArgumentException e) {
				// 이 화각에서는 계산 불가 -> 다음 화각
			}
		}
		return Double.isNaN(bestFov) ? OptionalDouble.empty() : OptionalDouble.of(bestFov);
	}

	// FloorPose 값 검증 메서드. 정상이면 null, 아니면 사용자 안내 문구
	private String findProblem(FloorPose pose) {
		if (pose.cameraHeight() <= 0) {
			return ORDER_MESSAGE;
		}
		if (pose.cameraHeight() < MIN_CAMERA_HEIGHT_MM || pose.cameraHeight() > MAX_CAMERA_HEIGHT_MM) {
			return HEIGHT_MESSAGE;
		}
		double ratio = pose.scaleRatio();
		if (ratio > MAX_SCALE_RATIO || ratio < 1 / MAX_SCALE_RATIO) {
			return SIZE_MESSAGE;
		}
		if (pose.skew() > MAX_SKEW) {
			return SHAPE_MESSAGE;
		}
		return null;
	}
}
