package com.team.lifestyle.util;

import org.springframework.stereotype.Component;

@Component
public class DepthEdgeDetector {

	// 판정 기준(1차 테스트로 임시 값 설정한거라 나중에 더 조정해야됨)
	private static final double JUMP_RATIO = 1.08; // 얼마나 바뀌어야 경계로 볼지. 기울기를 뺀 뒤에도 8% 넘게 바뀌면 경계
	private static final int HALF_SPAN = 6; // 얼마나 떨어진 곳끼리 비교할지. (약 12px에 걸쳐 흐리게 내므로 양옆 6픽셀씩)

	public static final byte CUT_RIGHT = 1; // 오른쪽 이웃과 끊김
	public static final byte CUT_DOWN = 2; // 아래 이웃과 끊김

	// 깊이 경계 검출 결과. 깊이가 끊기는 곳(ex 기둥 뒤 뒷벽)을 표시해서, 프론트가 그 사이의 메시를 잇지 않게 함
	public record DepthEdges(int width,		// 깊이 지도 가로 픽셀 수
							 int height, 	// 깊이 지도 세로 픽셀 수
							 float[] depthMm, // 흐린 경계 구간을 앞·뒤 값으로 정리한 깊이(mm). 길이 width × height, 행 순서
							 byte[] cuts, // 픽셀별 끊김 표시. 1 = 오른쪽 이웃과 끊김(CUT_RIGHT), 2 = 아래 이웃과 끊김(CUT_DOWN), 3 = 둘 다
							 double jumpRatio, // 경계로 판정한 기준값 (깊이가 이 비율 이상 바뀌면 경계). 프론트와 같은 기준을 쓰도록 함께 전달 
							 int cutCount) {} // 찾은 끊김 개수 (로그·검증용)

	
	public DepthEdges detect(float[] mm, int width, int height) {
		
		if (mm == null || mm.length != width * height) {
			throw new IllegalArgumentException("깊이 지도 크기가 맞지 않습니다.");
		}
		
		float[] out = mm.clone();
		byte[] cuts = new byte[mm.length];
		int count = 0;

		// 검출은 원본(mm)으로만 하고, 정리 결과는 out에 쓴다
		for (int y = 0; y < height; y++) {
			count += scanLine(mm, out, cuts, y * width, 1, width, CUT_RIGHT); // 가로
		}
		
		for (int x = 0; x < width; x++) {
			count += scanLine(mm, out, cuts, x, width, height, CUT_DOWN); // 세로
		}
		
		return new DepthEdges(width, height, out, cuts, JUMP_RATIO, count);
	}

	
	// 한 줄(행 또는 열) 검사. start = 첫 픽셀 index, stride = 다음 픽셀까지 index 차이, n = 픽셀 수
	private int scanLine(float[] mm, float[] out, byte[] cuts, int start, int stride, int n, byte flag) {
		
		int h = HALF_SPAN;
		double[] score = new double[n];

		for (int i = 2 * h; i < n - 2 * h; i++) {
			double uA = 1.0 / mm[start + (i - 2 * h) * stride];
			double uL = 1.0 / mm[start + (i - h) * stride];
			double uR = 1.0 / mm[start + (i + h) * stride];
			double uB = 1.0 / mm[start + (i + 2 * h) * stride];

			double actual = uR - uL; // 가운데 2h픽셀 변화
			double expected = (uL - uA) + (uB - uR); // 같은 면이면 바깥 기울기로 예측되는 변화
			// (가까운 쪽 1/거리 − 먼 쪽) / 먼 쪽 = 먼 거리 / 가까운 거리 − 1
			score[i] = Math.abs(actual - expected) / Math.min(uL, uR);
		}

		int count = 0;
		double minScore = JUMP_RATIO - 1;
		
		for (int i = 2 * h; i < n - 2 * h; i++) {
			double s = score[i];
			
			if (s < minScore || !isPeak(score, i, h)) {
				continue; // 흐린 구간(±h) 안에서 가장 큰 곳 한 곳만
			}
			
			snapAndCut(mm, out, cuts, start, stride, i, flag);
			count++;
		}
		
		return count;
	}

	// ±h 안에서 가장 큰 점수인지 (같은 값이면 오른쪽 하나만 남김)
	private static boolean isPeak(double[] score, int i, int h) {
		for (int k = 1; k <= h; k++) {
			if (score[i - k] > score[i] || score[i + k] >= score[i]) {
				return false;
			}
		}
		return true;
	}
	
	// i−h ~ i+h 사이 중간 깊이를 양 끝 값 중 가까운 쪽으로 맞추고, 바뀌는 지점에 끊김 표시
	private void snapAndCut(float[] mm, float[] out, byte[] cuts, int start, int stride, int i, byte flag) {
		int h = HALF_SPAN;
		float zL = mm[start + (i - h) * stride];
		float zR = mm[start + (i + h) * stride];
		double logL = Math.log(zL);
		double logR = Math.log(zR);

		int cutAt = i + h - 1; // 끝까지 왼쪽 값이면 마지막 쌍에서 끊는다
		boolean right = false; // 한 번 오른쪽으로 넘어가면 되돌아가지 않는다 (계단 하나만)
		
		for (int k = i - h + 1; k < i + h; k++) {
			int idx = start + k * stride;
			double lz = Math.log(mm[idx]);
			
			if (!right && Math.abs(lz - logR) < Math.abs(lz - logL)) {
				right = true;
				cutAt = k - 1;
			}
			
			out[idx] = right ? zR : zL;
		}
		
		cuts[start + cutAt * stride] |= flag; // cutAt과 그다음 픽셀 사이가 끊김
	}
}