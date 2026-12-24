package com.team.lifestyle.dto;

import java.math.BigDecimal;

//좌표는 Three.js 기준(x 오른쪽, y 위, z 카메라 쪽), 단위 mm. 카메라는 원점에서 -z 방향
public record VirtualPlacementResultDto(
		ImageInfo image,
		CameraInfo camera,
		FloorInfo floor,
		SpaceInfo space,
		FurnitureInfo furniture,
		DepthInfo depth,
//		EdgeInfo edges,
		ViewInfo view,
		String roomUrl // roomUrl: 방 메시 GLB 주소. null이면 방 메시 생성 실패. 프론트는 depth로 사진 메시를 그림
//		RestorationInfo restoration
		) {

	// 회전 적용 후 사진 크기 (브라우저에 보이는 방향)
	public record ImageInfo(int width, int height) {}

	// Three.js PerspectiveCamera에는 verticalFovDeg를 쓴다
	public record CameraInfo(double horizontalFovDeg, double verticalFovDeg, boolean fovFromExif) {}

	// origin = 뒤 왼쪽 모서리, 축은 길이 1
	public record FloorInfo(double[] origin, double[] widthAxis, double[] depthAxis, double[] up,
			double cameraHeightMm) {}

	public record SpaceInfo(BigDecimal widthMm, BigDecimal depthMm, BigDecimal heightMm) {}

	// position = 가구 바닥면 중심 (기본값: 공간 중심). 가구의 가로는 widthAxis, 깊이는 depthAxis 방향
	public record FurnitureInfo(Long optionId, String productName, BigDecimal widthMm, BigDecimal depthMm,
			BigDecimal heightMm, double[] position, String modelUrl) {}

	// 깊이 지도: width×height, 행 순서. 값 = 카메라 앞 방향 거리(mm), uint16 little-endian을 Base64로
	public record DepthInfo(int width, int height, String encoding, String data) {}
	
	// 깊이 경계. null이면 검출 실패(프론트는 기존 방식 사용)
	// data: 픽셀마다 2비트(1 = 오른쪽 이웃과 끊김, 2 = 아래 이웃과 끊김), 한 바이트에 4픽셀(낮은 비트부터), Base64
//	public record EdgeInfo(String encoding, String data, double jumpRatio, int cutCount) {}
	
	// 2.5D 시점 회전 범위(Yaw: 좌우 Pitch: 상하). 서버 설정값
	public record ViewInfo(double maxYawDeg, double maxPitchDeg) {}
		
	// 가려진 곳 복원용(기둥 뒤나 이런 곳). restored=false면 depth, image는 null
	// depth: 사진 깊이 지도와 같은 형식 (0 = 복원 안함), image: 복원 이미지 JPEG data URL
//	public record RestorationInfo(boolean restored, DepthInfo depth, String image) {}
}
