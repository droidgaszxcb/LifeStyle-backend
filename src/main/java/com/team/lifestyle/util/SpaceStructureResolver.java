package com.team.lifestyle.util;

import java.util.List;

import org.springframework.stereotype.Component;

import com.team.lifestyle.util.PlaneDetector.Plane;
import com.team.lifestyle.util.PlaneDetector.PlaneType;

// 5. 공간 구조 판단: 어떤 평면을 이어 붙일지 판단하는 규칙만 담은 클래스
// - 맞는 후보가 없으면 null
@Component
public class SpaceStructureResolver {

	private static final double MAX_DEPTH_MM = 20000; // 깊이 상한과 같게
	private static final double BELOW_FLOOR_TOL_MM = 30; // 바닥보다 이만큼 넘게 아래면 복원하지 않음

	// plane: 연장할 평면, minDepth: 이 평면이 가리던 물체보다 뒤에 있어야 하는 최소 거리(mm)
	public record Candidate(Plane plane, double minDepth) {
	}

	// point: 카메라 좌표의 복원 위치, t: 광선 방향(z=1 기준)으로 잰 거리 = 회전한 카메라에서의 깊이
	public record Hit(Plane plane, Vec3 point, double t) {
	}

	// 연장해도 되는 평면 종류
	public static boolean extendable(PlaneType type) {
		return type == PlaneType.FLOOR || type == PlaneType.WALL || type == PlaneType.HORIZONTAL;
	}

	// origin에서 dir 방향 광선이 후보 평면과 만나는 곳 중, 가리던 물체보다 뒤이면서 가장 가까운 곳
	// 카메라 위치에서 여러 후보 평면들과 부딪히는 지점을 모두 계산한 뒤, 물리적으로 타당하면서 가장 가까운 교점 하나를 찾아 반환
	// origin: 카메라 위치 dir: 바라보는 방향 벡터 candidates: 연장해 볼 후보 평면들과 최소 깊이 리스트 floor: 기준이 되는 바닥 평면
	public Hit resolve(Vec3 origin, Vec3 dir, List<Candidate> candidates, Plane floor) {
		
		Hit best = null;
		
		for (Candidate c : candidates) {
			Plane p = c.plane();
			
			// 연장 가능 여부 확인
			if (p == null || !extendable(p.type())) {
				continue;
			}
			
			// 평행 여부 확인. 내적 값 계산
			double denom = p.normal().dot(dir);
			
			if (Math.abs(denom) < 1e-9) {
				continue; // 광선이 평면과 평행( 내적값 0 = 평행)
			}
			
			// 교점까지의 거리(t) 계산
			double t = -(p.normal().dot(origin) + p.distance()) / denom;
			
			if (t < c.minDepth() || t > MAX_DEPTH_MM) {
				continue; // 가리던 물체보다 앞이거나 너무 멀면(20m 이상) 근거 없음
			}
			
			// 3d 좌표 복원
			Vec3 point = origin.add(dir.scale(t));
			
			if (floor != null && p != floor && floor.normal().dot(point) + floor.distance() < -BELOW_FLOOR_TOL_MM) {
				continue; // 바닥 아래 (바닥 normal은 카메라 쪽 = 위쪽이므로 음수면 바닥 아래)
			}
			
			if (best == null || t < best.t()) {
				best = new Hit(p, point, t);
			}
			
		}
		
		return best;
	}
}
