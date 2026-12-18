package com.team.lifestyle.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Component;

import com.team.lifestyle.util.DepthEdgeDetector.DepthEdges;
import com.team.lifestyle.util.FloorCalibrator.FloorPose;
import com.team.lifestyle.util.PlaneDetector.Plane;
import com.team.lifestyle.util.PlaneDetector.PlaneSegmentation;
import com.team.lifestyle.util.PlaneDetector.PlaneType;
import com.team.lifestyle.util.SpaceStructureResolver.Candidate;
import com.team.lifestyle.util.SpaceStructureResolver.Hit;

import lombok.RequiredArgsConstructor;

// 6 복원 영역 계산
// 가상 시점 회전 시 가려져 비어 보이는 영역을 탐지하고, 주변 평면을 연장해 원래 사진의 어느 픽셀을 어떤 평면으로 복원할지 계산하는 클래스
@Component
@RequiredArgsConstructor
public class RestoreAreaCalculator {

	// 3D 메시를 만들 때 원본 깊이 지도에서 몇 픽셀마다 정점(Vertex)을 하나씩 뽑을지 결정
	private static final int MESH_STEP = 2; // 메시 격자 간격
	// 구멍의 양쪽 끝 경계에서 먼 쪽 깊이 / 가까운 쪽 깊이 비율이 최소 이 값 이상이어야 앞 물체에 의한 가림으로 인정
	private static final double JUMP_RATIO = 1.08; // 가림 판정 깊이 비율
	// 카메라 렌즈 바로 앞은 무시
	private static final double NEAR_MM = 100; // 최소 렌더링 거리
	private static final int FILL_PASSES = 2; // 원래 사진 좌표로 옮길 때 생기는 작은 구멍 메우기 횟수
	private static final double MAX_DEPTH_MM = 20000; // 깊이 상한
	
	
	private final FloorCalibrator floorCalibrator;
	private final SpaceStructureResolver resolver;

	// depthMm: 원래 사진 기준(깊이 지도 크기, 행 순서) 픽셀마다 복원 깊이(mm, 0 = 복원 안함)
	// planes: 복원에 쓰인 평면, pixels: 복원 픽셀 수
	public record RestoreArea(int width, int height, float[] depthMm, List<Plane> planes, int pixels) {
	}

	
	// 8방향 회전 시점의 가려진 영역을 모두 수집하고 노이즈를 보정해 최종 복원 영역 지도(RestoreArea)를 반환
	public RestoreArea calculate(DepthEdges edges, PlaneSegmentation seg, FloorPose pose, double spaceWidthMm,
			double spaceDepthMm, double aspect, double horizontalFovDeg, double maxYawDeg, double maxPitchDeg) {
		
		int w = edges.width();
		int h = edges.height();
		double tanHalf = Math.tan(Math.toRadians(horizontalFovDeg) / 2);

		Plane[] planeById = new Plane[256];
		Plane floor = null;
		
		for (Plane p : seg.planes()) {
			planeById[p.id()] = p;
			if (p.type() == PlaneType.FLOOR) {
				floor = p;
			}
		}

		// 1. 사진 메시 (프론트와 같은 격자와 같은 끊김 규칙)
		int cols = (w - 1) / MESH_STEP + 1;
		int rows = (h - 1) / MESH_STEP + 1;
		
		Vec3[] verts = new Vec3[cols * rows];
		
		byte[] vertLabels = new byte[cols * rows];
		
		for (int j = 0; j < rows; j++) {
			
			int py = Math.min(j * MESH_STEP, h - 1);
			
			for (int i = 0; i < cols; i++) {
				
				int px = Math.min(i * MESH_STEP, w - 1);
				
				double[] n = floorCalibrator.toNormalized((px + 0.5) / w, (py + 0.5) / h, aspect, tanHalf);
				double z = edges.depthMm()[py * w + px];
				
				verts[j * cols + i] = new Vec3(n[0] * z, n[1] * z, z);
				
				vertLabels[j * cols + i] = seg.labels()[py * w + px];
			}
		}
		
		boolean[] drawCell = new boolean[cols * rows];
		
		for (int j = 0; j < rows - 1; j++) {
			
			for (int i = 0; i < cols - 1; i++) {
				
				drawCell[j * cols + i] = !cellHasCut(
											edges.cuts(), 
											w, 
											i * MESH_STEP, 
											j * MESH_STEP,
											Math.min((i + 1) * MESH_STEP, w - 1), 
											Math.min((j + 1) * MESH_STEP, h - 1));
			}
		}

		// 2. 회전 중심 = 공간 바닥 중심
		Vec3 pivot = pose.origin().add(pose.widthAxis().scale(spaceWidthMm / 2))
				.add(pose.depthAxis().scale(spaceDepthMm / 2));

		byte[] planeIds = new byte[w * h];
		float[] bestDepth = new float[w * h];
		Arrays.fill(bestDepth, Float.MAX_VALUE);

		// 3. 회전 범위의 끝 8곳 (가운데 제외). 범위 안에서는 끝으로 갈수록 드러나는 곳이 넓어진다
		for (double yaw : new double[] { -maxYawDeg, 0, maxYawDeg }) {
			for (double pitch : new double[] { -maxPitchDeg, 0, maxPitchDeg }) {
				
				if (yaw == 0 && pitch == 0) {
					continue;
				}
				
				collectFromView(yaw, 
								pitch, 
								pivot, 
								pose.up(), 
								verts, 
								vertLabels, 
								drawCell, 
								cols, 
								rows, 
								w, 
								h, 
								aspect,
								tanHalf, 
								planeById,
								floor, 
								planeIds, 
								bestDepth);
			}
		}

		// 4. 원래 사진 좌표로 옮기며 생긴 점 같은 빈칸 메우기 (이웃 8칸 중 5칸 이상이 같은 평면이면 채움)
		for (int pass = 0; pass < FILL_PASSES; pass++) {
			planeIds = fillSmallHoles(planeIds, w, h);
		}
		
		// 5. 픽셀 중심의 광선과 정해진 평면이 만나는 깊이를 다시 계산
		// (bestDepth는 투영 위치가 픽셀 중심과 어긋나고, 빈칸 메우기로 채운 픽셀에는 깊이가 없어서 쓰지 않음)
		float[] depthMm = new float[w * h];
		int pixels = 0;
		boolean[] used = new boolean[256];
				
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {

				int i = y * w + x;
						
				if (planeIds[i] == 0) {
					continue;
				}

				Plane p = planeById[planeIds[i] & 0xff];
				double[] n = floorCalibrator.toNormalized((x + 0.5) / w, (y + 0.5) / h, aspect, tanHalf);
				double z = planeDepth(p, n[0], n[1]);
						
				if (z <= NEAR_MM || z > MAX_DEPTH_MM) {
					continue; // 광선이 평면과 거의 평행하거나 너무 멀면 비워 둠
				}
				
				depthMm[i] = (float) z;
				pixels++;
				used[p.id()] = true;
			}
		}
		
		
		List<Plane> planes = new ArrayList<>();
		
		for (Plane p : seg.planes()) {
			
			if (used[p.id()]) {
				planes.add(p);
			}
		}
		
		return new RestoreArea(w, h, depthMm, planes, pixels);
	}

	// 원래 카메라에서 방향 (xn, yn, 1)인 광선이 평면 normal·P + distance = 0과 만나는 곳의 깊이(z)
	// 방향의 z가 1이라 광선 길이 t가 곧 깊이. 평면과 평행하거나 카메라 뒤면 0
	private double planeDepth(Plane p, double xn, double yn) {
		
		Vec3 dir = new Vec3(xn, yn, 1);
		double denom = p.normal().dot(dir);
		
		if (Math.abs(denom) < 1e-9) {
			return 0;
		}
		
		double t = -p.distance() / denom;
		
		return t > 0 ? t : 0;
	}
	
	// 한 시점에서: 사진 메시를 다시 그리고, 구멍을 SpaceStructureResolver으로 채워 원래 사진 픽셀에 기록
	// 특정 각도(yaw, pitch)로 회전한 시점에서 메시를 그린 뒤, 구멍을 찾아 배경 평면으로 채우고 원본 사진 픽셀에 기록
	private void collectFromView(double yawDeg, 
								 double pitchDeg, 
								 Vec3 pivot, 
								 Vec3 up, 
								 Vec3[] verts, 
								 byte[] vertLabels,
								 boolean[] drawCell, 
								 int cols, 
								 int rows, 
								 int w, 
								 int h, 
								 double aspect, 
								 double tanHalf, 
								 Plane[] planeById,
								 Plane floor, 
								 byte[] planeIds, 
								 float[] bestDepth) {
		
		double yaw = Math.toRadians(yawDeg);
		double pitch = Math.toRadians(pitchDeg);
		Vec3 xAxis = new Vec3(1, 0, 0);

		// 프론트 updateCamera와 같은 회전: 위아래(원래 카메라 x축) → 좌우(바닥 up축), 회전 중심 pivot
		Vec3 camPos = rotate(rotate(pivot.scale(-1), xAxis, pitch), up, yaw).add(pivot);

		// 3D 점 → 회전한 카메라의 화면 좌표(픽셀)와 깊이
		int count = verts.length;
		float[] sx = new float[count];
		float[] sy = new float[count];
		float[] sz = new float[count];

		for (int k = 0; k < count; k++) {
			
			Vec3 local = toView(verts[k], camPos, up, xAxis, yaw, pitch);
			
			sz[k] = (float) local.z();
			sx[k] = (float) ((local.x() / local.z() / (2 * tanHalf) + 0.5) * w);
			sy[k] = (float) ((local.y() / local.z() / (2 * tanHalf * aspect) + 0.5) * h);
		}

		// 깊이 버퍼에 메시 그리기 (가까운 면이 남음)
		float[] zbuf = new float[w * h];
		byte[] lbuf = new byte[w * h];
		
		Arrays.fill(zbuf, Float.MAX_VALUE);
		
		for (int j = 0; j < rows - 1; j++) {
			
			for (int i = 0; i < cols - 1; i++) {
				
				if (!drawCell[j * cols + i]) {
					continue;
				}
				
				int a = j * cols + i;
				int b = a + 1;
				int c = a + cols;
				int e = c + 1;
				
				drawTriangle(sx, sy, sz, a, c, b, firstLabel(vertLabels, a, c, b), zbuf, lbuf, w, h);
				drawTriangle(sx, sy, sz, b, c, e, firstLabel(vertLabels, b, c, e), zbuf, lbuf, w, h);
			}
		}

		// 구멍: 가로 줄과 세로 줄로 훑어 양 끝 중 먼 쪽의 평면을 후보로 (먼 쪽 = 가려졌던 배경)
		byte[] rowPlane = new byte[w * h];
		float[] rowNear = new float[w * h];
		byte[] colPlane = new byte[w * h];
		float[] colNear = new float[w * h];
		
		for (int y = 0; y < h; y++) {
			scanHoles(zbuf, lbuf, y * w, 1, w, rowPlane, rowNear);
		}
		
		for (int x = 0; x < w; x++) {
			scanHoles(zbuf, lbuf, x, w, h, colPlane, colNear);
		}

		// 구멍 픽셀마다 SpaceStructureResolver로 평면을 정하고, 그 3D 위치가 원래 사진의 어느 픽셀인지 기록
		List<Candidate> candidates = new ArrayList<>(2);
		
		for (int y = 0; y < h; y++) {
			
			for (int x = 0; x < w; x++) {
				
				int i = y * w + x;
				
				if (rowPlane[i] == 0 && colPlane[i] == 0) {
					continue;
				}
				
				candidates.clear();
				
				if (rowPlane[i] != 0) {
					candidates.add(new Candidate(planeById[rowPlane[i] & 0xff], rowNear[i]));
				}
				
				if (colPlane[i] != 0) {
					candidates.add(new Candidate(planeById[colPlane[i] & 0xff], colNear[i]));
				}
				
				// 바닥은 가장 확실한 평면이라 항상 후보에 넣는다. 벽과 바닥 중 가까운 쪽이 골라져 바닥 모서리가 생긴다
				if (floor != null) {
					float near = rowPlane[i] != 0 && colPlane[i] != 0 ? Math.min(rowNear[i], colNear[i])
							: rowPlane[i] != 0 ? rowNear[i] : colNear[i];
					candidates.add(new Candidate(floor, near));
				}

				// 회전한 카메라의 이 픽셀 광선 (원래 카메라 좌표). z=1 기준 방향이라 t가 곧 회전한 카메라의 깊이
				double[] n = floorCalibrator.toNormalized((x + 0.5) / w, (y + 0.5) / h, aspect, tanHalf);
				
				Vec3 dir = toWorldDir(new Vec3(n[0], n[1], 1), up, xAxis, yaw, pitch);
				Hit hit = resolver.resolve(camPos, dir, candidates, floor);
				
				if (hit == null) {
					continue; // 근거 없으면 비워 둠
				}

				Vec3 p = hit.point();
				
				if (p.z() <= NEAR_MM) {
					continue;
				}
				
				double rx = p.x() / p.z() / (2 * tanHalf) + 0.5;
				double ry = p.y() / p.z() / (2 * tanHalf * aspect) + 0.5;
				
				if (rx < 0 || rx >= 1 || ry < 0 || ry >= 1) {
					continue; // 원래 사진 밖이면 색을 가져올 곳이 없음
				}
				
				int oi = (int) (ry * h) * w + (int) (rx * w);
				
				// 같은 픽셀에 여러 평면이 오면 원래 카메라에서 더 가까운 평면 (방 안에서 먼저 보이는 면)
				if (p.z() < bestDepth[oi]) {
					bestDepth[oi] = (float) p.z();
					planeIds[oi] = (byte) hit.plane().id();
				}
			}
		}
	}

	// 한 줄(행 또는 열)에서 구멍 구간을 찾아, 양 끝이 모두 그려져 있고 깊이 차이가 있으면 먼 쪽 평면을 후보로 기록
	// 깊이 버퍼를 가로·세로 한 줄씩 훑어 앞 물체에 가려진 구멍 구간과 배경 평면 후보를 추출합니다.
	private void scanHoles(float[] zbuf, byte[] lbuf, int start, int stride, int n, byte[] plane, float[] near) {
		
		int k = 0;
		
		while (k < n) {
			
			if (zbuf[start + k * stride] != Float.MAX_VALUE) {
				k++;
				continue;
			}
			
			int k0 = k;
			
			while (k < n && zbuf[start + k * stride] == Float.MAX_VALUE) {
				k++;
			}
			
			int k1 = k - 1;
			
			if (k0 == 0 || k1 == n - 1) {
				continue; // 화면 가장자리에 닿은 구멍 = 사진 밖이 드러난 곳 → 근거 없음
			}
			
			int left = start + (k0 - 1) * stride;
			int right = start + (k1 + 1) * stride;
			int far = zbuf[left] > zbuf[right] ? left : right;
			int nearIdx = far == left ? right : left;
			
			if (zbuf[far] / zbuf[nearIdx] < JUMP_RATIO || lbuf[far] == 0) {
				continue; // 깊이 차이가 없거나(가림 아님) 먼 쪽이 평면이 아님 → 근거 없음
			}
			
			for (int q = k0; q <= k1; q++) {
				plane[start + q * stride] = lbuf[far];
				near[start + q * stride] = zbuf[nearIdx];
			}
		}
	}

	// 삼각형을 깊이 버퍼에 그린다 (무게중심 좌표로 안쪽 판정, 깊이는 화면에서 선형 보간)
	// 무게중심 좌표를 이용해 3D 삼각형을 2D 화면의 깊이 버퍼(zbuf)와 라벨 버퍼(lbuf)에 래스터화합니다.
	private void drawTriangle(	float[] sx, 
								float[] sy, 
								float[] sz, 
								int a, 
								int b, 
								int c, 
								byte label, 
								float[] zbuf,
								byte[] lbuf, 
								int w, 
								int h) {
		
		if (sz[a] <= NEAR_MM || sz[b] <= NEAR_MM || sz[c] <= NEAR_MM) {
			return;
		}
		
		double area = edge(sx[a], sy[a], sx[b], sy[b], sx[c], sy[c]);
		
		if (Math.abs(area) < 1e-9) {
			return;
		}
		
		int minX = Math.max(0, (int) Math.floor(Math.min(sx[a], Math.min(sx[b], sx[c]))));
		int maxX = Math.min(w - 1, (int) Math.ceil(Math.max(sx[a], Math.max(sx[b], sx[c]))));
		int minY = Math.max(0, (int) Math.floor(Math.min(sy[a], Math.min(sy[b], sy[c]))));
		int maxY = Math.min(h - 1, (int) Math.ceil(Math.max(sy[a], Math.max(sy[b], sy[c]))));
		
		for (int y = minY; y <= maxY; y++) {
			
			double py = y + 0.5;
			
			for (int x = minX; x <= maxX; x++) {
				
				double px = x + 0.5;
				double w0 = edge(sx[b], sy[b], sx[c], sy[c], px, py) / area;
				double w1 = edge(sx[c], sy[c], sx[a], sy[a], px, py) / area;
				double w2 = 1 - w0 - w1;
				
				if (w0 < 0 || w1 < 0 || w2 < 0) {
					continue;
				}
				
				float z = (float) (w0 * sz[a] + w1 * sz[b] + w2 * sz[c]);
				
				int i = y * w + x;
				
				if (z < zbuf[i]) {
					zbuf[i] = z;
					lbuf[i] = label;
				}
			}
		}
	}

	// 픽셀이 삼각형 변의 안쪽인지 판별하기 위해 두 벡터의 외적(면적)을 계산합니다.
	private double edge(double x0, double y0, double x1, double y1, double px, double py) {
		return (x1 - x0) * (py - y0) - (y1 - y0) * (px - x0);
	}

	// 삼각형 세 꼭짓점 중 유효한(0이 아닌) 첫 번째 평면 ID를 반환합니다.
	private byte firstLabel(byte[] labels, int a, int b, int c) {
		return labels[a] != 0 ? labels[a] : labels[b] != 0 ? labels[b] : labels[c];
	}

	// 프론트 cellHasCut과 같은 규칙: 칸의 반열린 구간 [px0, px1) × [py0, py1)에 끊김이 있으면 그리지 않음
	// 격자 칸 내부에 깊이 단절선(cuts)이 포함되어 있는지 확인해 경계면 늘어짐을 방지합니다.
	private boolean cellHasCut(byte[] cuts, int w, int px0, int py0, int px1, int py1) {
		for (int y = py0; y < py1; y++) {
			for (int x = px0; x < px1; x++) {
				if (cuts[y * w + x] != 0) {
					return true;
				}
			}
		}
		return false;
	}

	// 좌표 역투영 과정에서 생긴 1픽셀 크기의 미세한 빈칸을 주변 8이웃 다수결(5칸 이상)로 메웁니다.
	private byte[] fillSmallHoles(byte[] ids, int w, int h) {
		byte[] out = ids.clone();
		int[] votes = new int[256];
		for (int y = 1; y < h - 1; y++) {
			for (int x = 1; x < w - 1; x++) {
				int i = y * w + x;
				if (ids[i] != 0) {
					continue;
				}
				Arrays.fill(votes, 0);
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						votes[ids[i + dy * w + dx] & 0xff]++;
					}
				}
				for (int id = 1; id < 256; id++) {
					if (votes[id] >= 5) {
						out[i] = (byte) id;
						break;
					}
				}
			}
		}
		return out;
	}

	// 원래 카메라 좌표의 점 → 회전한 카메라 좌표 (회전의 역순으로 되돌린다)
	// 원래 카메라 기준 3D 좌표를 회전한 카메라 기준 로컬 좌표로 변환합니다.
	private Vec3 toView(Vec3 p, Vec3 camPos, Vec3 up, Vec3 xAxis, double yaw, double pitch) {
		return rotate(rotate(p.sub(camPos), up, -yaw), xAxis, -pitch);
	}

	// 회전한 카메라 기준 방향 → 원래 카메라 좌표 방향
	// 회전한 카메라의 픽셀 광선 방향을 원래 카메라 좌표계 방향 벡터로 변환합니다.
	private Vec3 toWorldDir(Vec3 d, Vec3 up, Vec3 xAxis, double yaw, double pitch) {
		return rotate(rotate(d, xAxis, pitch), up, yaw);
	}

	// 로드리게스 회전: v를 단위 축 k 기준으로 angle(라디안)만큼 회전
	// • 로드리게스 회전 공식을 사용해 3D 벡터를 특정 축 기준으로 회전시킵니다.
	private Vec3 rotate(Vec3 v, Vec3 k, double angle) {
		
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		
		return v.scale(cos).add(k.cross(v).scale(sin)).add(k.scale(k.dot(v) * (1 - cos)));
	}
}
