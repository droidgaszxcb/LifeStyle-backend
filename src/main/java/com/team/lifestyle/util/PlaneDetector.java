package com.team.lifestyle.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.springframework.stereotype.Component;

import com.team.lifestyle.util.DepthEdgeDetector.DepthEdges;
import com.team.lifestyle.util.FloorCalibrator.FloorPose;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class PlaneDetector {

	// 판정 기준
	private static final double MIN_TOL_MM = 20; // 평면에서 이 거리 안이면 같은 면
	private static final double REL_TOL = 0.02; // 멀수록 깊이 오차가 커서 거리의 2%까지 허용
	private static final int SAMPLE_STEP = 2; // RANSAC 후보는 2픽셀 간격 점만 사용
	private static final int EVAL_POINTS = 3000; // 후보 평면 점수는 무작위 3000점으로 계산 (속도)
	private static final int ITER_2D = 200;
	private static final int ITER_3D = 500;
	private static final double VERTICAL_ACCEPT = 0.8; // 수직 평면 내점이 기울기 허용 평면의 80% 이상이면 수직 채택
	private static final double MAX_WALL_TILT_DEG = 25; // 수직에서 이 각도 안이면 벽
	private static final double HORIZONTAL_DEG = 15; // 수평에서 이 각도 안이면 수평면 (천장·상판)
	private static final int MAX_PLANES = 8; // 바닥을 뺀 최대 평면 수
	private static final int MIN_REGION_PIXELS = 2000; // 이보다 작은 조각은 평면으로 보지 않음 (686×518의 약 0.6%)
	private static final long SEED = 42; // 같은 사진이면 같은 결과 (테스트 재현)

	private final FloorCalibrator floorCalibrator;

	public enum PlaneType {
		FLOOR, WALL, HORIZONTAL, OTHER
	}

	// 평면: normal * P + distance = 0 (카메라 좌표 x 오른쪽, y 아래, z 앞, 단위 mm)
	// normal은 카메라 쪽을 향하고, distance는 카메라에서 평면까지 거리
	public record Plane(int id, 
						PlaneType type, 
						Vec3 normal, 
						double distance, // 화면용: 깊이에 맞춘 평면
						Vec3 measureNormal, 
						double measureDistance, // 치수용: 벽이면 바닥에 수직으로 세운 평면, 그 외는 화면용과 같음
						boolean verticalFit, // 수직 조건(2D RANSAC)으로 찾았는지
						int pixels) {}// 이 평면으로 표시된 픽셀 수

	// labels: 픽셀별 평면 id (0 = 어느 평면도 아님). 깊이 지도와 같은 행 순서
	public record PlaneSegmentation(int width, int height, byte[] labels, List<Plane> planes) {
	}

	private record Candidate(Vec3 normal, double distance, int inliers) {
	}

	private record Region(int pixels, Vec3 centroid) {
	}

	public PlaneSegmentation detect(DepthEdges edges, FloorPose pose, double aspect, double horizontalFovDeg) {
		int w = edges.width();
		int h = edges.height();
		double tanHalf = Math.tan(Math.toRadians(horizontalFovDeg) / 2);

		// 1. 픽셀마다 카메라 좌표 3D 점(mm). 경계를 정리한 깊이를 쓴다
		Vec3[] points = new Vec3[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int i = y * w + x;
				double[] n = floorCalibrator.toNormalized((x + 0.5) / w, (y + 0.5) / h, aspect, tanHalf);
				double z = edges.depthMm()[i];
				points[i] = new Vec3(n[0] * z, n[1] * z, z);
			}
		}

		byte[] labels = new byte[w * h];
		List<Plane> planes = new ArrayList<>();
		Random random = new Random(SEED);
		Vec3 up = pose.up();

		// 2. 바닥: 보정한 바닥 평면을 그대로 쓴다 (깊이 스케일을 바닥에 맞췄으므로 깊이와도 맞음)
		Candidate floor = facing(up, up.dot(pose.origin()));
		Region floorRegion = labelRegions(floor, edges, points, labels, 1);
		if (floorRegion.pixels() > 0) {
			planes.add(new Plane(1, PlaneType.FLOOR, floor.normal(), floor.distance(), floor.normal(), floor.distance(),
					false, floorRegion.pixels()));
		}

		// 3. 남은 점에서 가장 많은 점을 지나는 평면을 하나씩 찾는다
		for (int k = 0; k < MAX_PLANES; k++) {
			List<Vec3> samples = evalSamples(points, labels, w, h, random);
			if (samples.size() < 100) {
				break;
			}

			Candidate vertical = ransacVertical(samples, up, random);
			Candidate free = ransac3d(samples, random);
			if (free == null) {
				break;
			}

			Candidate chosen;
			PlaneType type;
			boolean verticalFit;
			if (vertical != null && vertical.inliers() >= VERTICAL_ACCEPT * free.inliers()) {
				chosen = vertical; // 수직으로도 충분히 맞음 → 화면용 = 치수용
				type = PlaneType.WALL;
				verticalFit = true;
			} else {
				chosen = free;
				double cosUp = Math.abs(free.normal().dot(up)); // 0 = 수직 벽, 1 = 수평면
				if (cosUp >= Math.cos(Math.toRadians(HORIZONTAL_DEG))) {
					type = PlaneType.HORIZONTAL;
				} else if (cosUp <= Math.sin(Math.toRadians(MAX_WALL_TILT_DEG))) {
					type = PlaneType.WALL;
				} else {
					type = PlaneType.OTHER;
				}
				verticalFit = false;
			}

			int id = planes.size() + 1;
			Region region = labelRegions(chosen, edges, points, labels, id);
			if (region.pixels() == 0) {
				break; // 가장 큰 후보도 이어진 조각이 작으면 더 찾지 않는다
			}

			// 치수용: 기울어 보이는 벽은 법선의 수직 성분을 빼서 바닥에 수직으로 세운다
			Candidate measure = chosen;
			if (type == PlaneType.WALL && !verticalFit) {
				Vec3 horizontal = chosen.normal().sub(up.scale(chosen.normal().dot(up))).normalize();
				measure = facing(horizontal, horizontal.dot(region.centroid()));
			}
			planes.add(new Plane(id, type, chosen.normal(), chosen.distance(), measure.normal(), measure.distance(),
					verticalFit, region.pixels()));
		}

		return new PlaneSegmentation(w, h, labels, planes);
	}

	// 아직 평면으로 표시되지 않은 점 중 2픽셀 간격 점에서 무작위 EVAL_POINTS개
	private List<Vec3> evalSamples(Vec3[] points, byte[] labels, int w, int h, Random random) {
		List<Vec3> all = new ArrayList<>();
		for (int y = 0; y < h; y += SAMPLE_STEP) {
			for (int x = 0; x < w; x += SAMPLE_STEP) {
				int i = y * w + x;
				if (labels[i] == 0) {
					all.add(points[i]);
				}
			}
		}
		if (all.size() <= EVAL_POINTS) {
			return all;
		}
		List<Vec3> picked = new ArrayList<>(EVAL_POINTS);
		for (int k = 0; k < EVAL_POINTS; k++) {
			picked.add(all.get(random.nextInt(all.size())));
		}
		return picked;
	}

	// 수직 조건: 두 점의 수평 방향으로 벽 방향을 정하고, 법선 = 위 방향 × 벽 방향 (항상 수평)
	private Candidate ransacVertical(List<Vec3> samples, Vec3 up, Random random) {
		Candidate best = null;
		for (int it = 0; it < ITER_2D; it++) {
			Vec3 a = samples.get(random.nextInt(samples.size()));
			Vec3 b = samples.get(random.nextInt(samples.size()));
			Vec3 along = b.sub(a);
			along = along.sub(up.scale(along.dot(up))); // 수평 성분만
			if (along.length() < 100) {
				continue; // 수평으로 10cm 이상 떨어져야 방향이 안정적
			}
			Vec3 normal = up.cross(along).normalize();
			Candidate c = countInliers(facing(normal, normal.dot(a)), samples);
			if (best == null || c.inliers() > best.inliers()) {
				best = c;
			}
		}
		return best;
	}

	// 기울기 허용: 세 점으로 평면
	private Candidate ransac3d(List<Vec3> samples, Random random) {
		Candidate best = null;
		for (int it = 0; it < ITER_3D; it++) {
			Vec3 a = samples.get(random.nextInt(samples.size()));
			Vec3 b = samples.get(random.nextInt(samples.size()));
			Vec3 c = samples.get(random.nextInt(samples.size()));
			Vec3 cross = b.sub(a).cross(c.sub(a));
			if (cross.length() < 10_000) {
				continue; // 세 점이 거의 한 줄이면 평면이 불안정 (삼각형 넓이 5000mm² 미만)
			}
			Vec3 normal = cross.normalize();
			Candidate cand = countInliers(facing(normal, normal.dot(a)), samples);
			if (best == null || cand.inliers() > best.inliers()) {
				best = cand;
			}
		}
		return best;
	}

	private Candidate countInliers(Candidate plane, List<Vec3> samples) {
		int count = 0;
		for (Vec3 p : samples) {
			if (fits(plane, p)) {
				count++;
			}
		}
		return new Candidate(plane.normal(), plane.distance(), count);
	}

	private boolean fits(Candidate plane, Vec3 p) {
		double gap = Math.abs(plane.normal().dot(p) + plane.distance());
		return gap <= Math.max(MIN_TOL_MM, REL_TOL * p.z());
	}

	// 평면 normal · P = c 를 "normal이 카메라 쪽, distance > 0" 형태로 맞춘다
	private Candidate facing(Vec3 normal, double c) {
		return c > 0 ? new Candidate(normal.scale(-1), c, 0) : new Candidate(normal, -c, 0);
	}

	// 평면에 맞는 픽셀을 끊김 표시를 넘지 않게 4방향으로 이어 붙이고, MIN_REGION_PIXELS 이상인 조각만 id로 표시
	private Region labelRegions(Candidate plane, DepthEdges edges, Vec3[] points, byte[] labels, int id) {
		int w = edges.width();
		int h = edges.height();
		int n = w * h;
		byte[] cuts = edges.cuts();

		boolean[] fits = new boolean[n];
		for (int i = 0; i < n; i++) {
			fits[i] = labels[i] == 0 && fits(plane, points[i]);
		}

		boolean[] seen = new boolean[n];
		int[] queue = new int[n];
		int[] next = new int[4];
		int total = 0;
		double sx = 0;
		double sy = 0;
		double sz = 0;

		for (int start = 0; start < n; start++) {
			if (!fits[start] || seen[start]) {
				continue;
			}
			int head = 0;
			int tail = 0;
			queue[tail++] = start;
			seen[start] = true;
			while (head < tail) {
				int i = queue[head++];
				int x = i % w;
				int y = i / w;
				int count = 0;
				if (x + 1 < w && (cuts[i] & DepthEdgeDetector.CUT_RIGHT) == 0)
					next[count++] = i + 1;
				if (x > 0 && (cuts[i - 1] & DepthEdgeDetector.CUT_RIGHT) == 0)
					next[count++] = i - 1;
				if (y + 1 < h && (cuts[i] & DepthEdgeDetector.CUT_DOWN) == 0)
					next[count++] = i + w;
				if (y > 0 && (cuts[i - w] & DepthEdgeDetector.CUT_DOWN) == 0)
					next[count++] = i - w;
				for (int k = 0; k < count; k++) {
					int j = next[k];
					if (fits[j] && !seen[j]) {
						seen[j] = true;
						queue[tail++] = j;
					}
				}
			}
			if (tail < MIN_REGION_PIXELS) {
				continue; // 작은 조각은 우연히 평면에 걸친 점으로 본다
			}
			for (int q = 0; q < tail; q++) {
				int i = queue[q];
				labels[i] = (byte) id;
				sx += points[i].x();
				sy += points[i].y();
				sz += points[i].z();
			}
			total += tail;
		}
		Vec3 centroid = total == 0 ? null : new Vec3(sx / total, sy / total, sz / total);
		return new Region(total, centroid);
	}
}