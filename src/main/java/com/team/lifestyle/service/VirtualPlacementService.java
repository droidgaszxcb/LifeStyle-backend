package com.team.lifestyle.service;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.team.lifestyle.ai.DepthEstimationClient;
import com.team.lifestyle.ai.DepthEstimationClient.DepthMap;
import com.team.lifestyle.ai.VirtualPlacementClient;
import com.team.lifestyle.dto.VirtualPlacementOptionDto;
import com.team.lifestyle.dto.VirtualPlacementRequest;
import com.team.lifestyle.dto.VirtualPlacementResultDto;
import com.team.lifestyle.dto.VirtualPlacementResultDto.CameraInfo;
import com.team.lifestyle.dto.VirtualPlacementResultDto.DepthInfo;
//import com.team.lifestyle.dto.VirtualPlacementResultDto.EdgeInfo;
import com.team.lifestyle.dto.VirtualPlacementResultDto.FloorInfo;
import com.team.lifestyle.dto.VirtualPlacementResultDto.FurnitureInfo;
import com.team.lifestyle.dto.VirtualPlacementResultDto.ImageInfo;
//import com.team.lifestyle.dto.VirtualPlacementResultDto.RestorationInfo;
import com.team.lifestyle.dto.VirtualPlacementResultDto.SpaceInfo;
import com.team.lifestyle.dto.VirtualPlacementResultDto.ViewInfo;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckDto;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckRequest;
import com.team.lifestyle.dto.VirtualPlacementStatusDto;
import com.team.lifestyle.entity.AiUsageEntity;
import com.team.lifestyle.entity.FurnitureSpecEntity;
import com.team.lifestyle.enums.AiFeatureType;
import com.team.lifestyle.enums.AiUsageStatus;
import com.team.lifestyle.enums.SizeCheckResult;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.FurnitureSpecRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.util.FloorCalibrator;
import com.team.lifestyle.util.FloorCalibrator.Calibration;
import com.team.lifestyle.util.FloorCalibrator.DepthScale;
import com.team.lifestyle.util.FloorCalibrator.FloorPoint;
import com.team.lifestyle.util.FloorCalibrator.FloorPose;
import com.team.lifestyle.util.PhotoExif;
import com.team.lifestyle.util.Vec3;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class VirtualPlacementService {

	// 공간 한 변 최대 크기
	private static final BigDecimal MAX_SPACE_MM = new BigDecimal("100000");
	private static final long MAX_ROOM_IMAGE_BYTES = 10L * 1024 * 1024;
	private static final int MIN_SHORT_SIDE = 518; // 깊이 모델 입력의 짧은 변
	private static final long MAX_PIXELS = 50_000_000L;
	private static final long VIRTUAL_TIMEOUT_SECONDS = 120;
//	private static final long RESTORE_IMAGE_SKIP_SECONDS = 90; // 작업 시작 후 이 시간이 지났으면 7단계 생략 (120초 제한 대비)
	private static final int SEND_IMAGE_LONG_SIDE = 2048; // ai server로 보낼 사진의 긴 변 최대
	private static final float SEND_JPEG_QUALITY = 0.92f;
	private static final String DEPTH_MODEL_NAME = "depth-anything-v2-small";
	private static final String INVALID_SPACE = "INVALID_SPACE";
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final Map<String, String> IMAGE_MIME_TYPES = Map.of("jpg", "image/jpeg", "jpeg", "image/jpeg", "png",
			"image/png", "webp", "image/webp");
	private static final Logger log = LoggerFactory.getLogger(VirtualPlacementService.class);

	private final ProductRepository productRepository;
	private final FurnitureSpecRepository furnitureSpecRepository;
	private final AiUsageService aiUsageService;
	private final PhotoExif photoExif;
	private final FloorCalibrator floorCalibrator;
	private final DepthEstimationClient depthClient;
	private final TaskExecutor taskExecutor;
	private final JsonMapper jsonMapper;
//	private final DepthEdgeDetector depthEdgeDetector;
//	private final PlaneDetector planeDetector;
//	private final RestoreAreaCalculator restoreAreaCalculator;
//	private final RestoreImageComposer restoreImageComposer;
	private final VirtualPlacementClient placementClient;
	
	private record PlacementTask(Long taskId, 
								String requestKey, 
								Path roomImagePath, 
								int orientation,
								Calibration calibration, 
								List<FloorPoint> floorPoints, 
								VirtualPlacementOptionDto option,
								BigDecimal spaceWidth, 
								BigDecimal spaceDepth, 
								BigDecimal spaceHeight,
								long acceptedAt) {
	}

	@Value("${app.image.base-url}")
	private String imageBaseUrl;

	@Value("${app.placement.temp-dir}")
	private Path placementTempDir;

	// 좌우 이동 각도
	@Value("${app.placement.max-yaw-deg}")
	private double maxYawDeg;

	// 상하 이동 각도
	@Value("${app.placement.max-pitch-deg}")
	private double maxPitchDeg;
	
	// 120초 중 결과 저장·상태 확인용으로 남겨 둘 시간
	@Value("${app.placement.room-margin-seconds}")
	private long roomMarginSeconds;
	
	@Transactional(readOnly = true)
	public List<VirtualPlacementOptionDto> getPlacementOptions() {

		List<VirtualPlacementOptionDto> options = productRepository.findPlacementOptions(imageBaseUrl);

		return options;
	}

	@Transactional(readOnly = true)
	public VirtualPlacementSizeCheckDto checkSize(VirtualPlacementSizeCheckRequest request) {

		validateSizeCheck(request);

		FurnitureSpecEntity spec = furnitureSpecRepository.findByProductOptionId(request.getOptionId()).orElse(null);

		if (spec == null) {
			return new VirtualPlacementSizeCheckDto(SizeCheckResult.UNKNOWN, null, null, null, null, null, null);
		}

		BigDecimal widthMargin = request.getSpaceWidth().subtract(spec.getWidthMm());
		BigDecimal depthMargin = request.getSpaceDepth().subtract(spec.getDepthMm());
		BigDecimal heightMargin = request.getSpaceHeight().subtract(spec.getHeightMm());

		boolean fits = widthMargin.signum() >= 0 && depthMargin.signum() >= 0 && heightMargin.signum() >= 0;

		return new VirtualPlacementSizeCheckDto(fits ? SizeCheckResult.FIT : SizeCheckResult.OVER, spec.getWidthMm(),
				spec.getDepthMm(), spec.getHeightMm(), widthMargin, depthMargin, heightMargin);
	}

	// 입력 검증
	private void validateSizeCheck(VirtualPlacementSizeCheckRequest request) {

		if (request.getOptionId() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "optionId", "가구 옵션을 선택해 주세요.");
		}
		checkSpace("spaceWidth", request.getSpaceWidth());
		checkSpace("spaceDepth", request.getSpaceDepth());
		checkSpace("spaceHeight", request.getSpaceHeight());
	}

	// 상품 정보(가로세로높이) 검증
	private void checkSpace(String field, BigDecimal value) {
		if (value == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, field, "공간 크기를 입력해 주세요.");
		}
		if (value.signum() <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, field, "0보다 커야 합니다.");
		}
		if (value.compareTo(MAX_SPACE_MM) > 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, field, "100,000mm 이하로 입력해 주세요.");
		}
	}

	// 가상 가구 배치 요청에 대한 작업 생성
	public VirtualPlacementStatusDto createPlacementTask(Long memberId, VirtualPlacementRequest request) {

		// 1. 이용 한도
		aiUsageService.validateAiAvailability(memberId, AiFeatureType.FURNITURE_PLACEMENT);

		// 2. 입력 검증
		if (request.getOptionId() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "optionId", "가구 옵션을 선택해 주세요.");
		}
		checkSpace("spaceWidth", request.getSpaceWidth());
		checkSpace("spaceDepth", request.getSpaceDepth());
		checkSpace("spaceHeight", request.getSpaceHeight());
		List<FloorPoint> floorPoints = toFloorPoints(request.getFloorPoints());

		VirtualPlacementOptionDto option = productRepository.findPlacementOption(request.getOptionId(), imageBaseUrl)
				.orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "optionId", "배치할 수 없는 가구 옵션입니다."));

		String requestKey = UUID.randomUUID().toString();

		// 3. 사진 저장 → 해상도·회전·화각 → 바닥 자세 (실패하면 이용 횟수 차감 없이 400)
		Path roomImagePath = saveValidatedRoomImage(request.getRoomImage(), requestKey);
		int orientation;
		// 가로 화각, 메타데이터 사용여부, 카메라 위치 및 각도 정보 담는 클래스
		Calibration calibration;
		try {
			// 사진의 회전값
			orientation = photoExif.orientation(roomImagePath);
			// 사진의 정면 위치 기준 가로세로 크기
			Dimension size = readDisplaySize(roomImagePath, orientation);
			// 종횡비
			double aspect = (double) size.height / size.width;
			// 가로 화각(HFOV, Horizontal Field of View)
			OptionalDouble exifFov = photoExif.horizontalFov(roomImagePath, size.width, size.height);
			
			//화각 및 카메라 위치 및 각도 정보 값 계산
			calibration = floorCalibrator.calibrate(floorPoints, request.getSpaceWidth().doubleValue(),
					request.getSpaceDepth().doubleValue(), aspect, exifFov);
		} catch (IllegalArgumentException e) {
			deleteRoomImage(requestKey);
			throw new BusinessException(ErrorCode.INVALID_INPUT, "floorPoints", e.getMessage());
		} catch (RuntimeException e) {
			deleteRoomImage(requestKey);
			throw e;
		}

		// 4. 이용 기록
		AiUsageEntity usage = AiUsageEntity.builder()
								.memberId(memberId)
								.productOptionId(option.getOptionId())
								.featureType(AiFeatureType.FURNITURE_PLACEMENT.name())
								.requestKey(requestKey)
								.entryType("REQUEST")
								.attemptNo(0)
								.requestStatus(AiUsageStatus.PENDING.name())
								.quotaCount((short) 1)
								.requestedAt(LocalDateTime.now(SEOUL))
								.modelName(DEPTH_MODEL_NAME)
								.build();

		Long taskId;
		
		try {
			// 이용 한도 저장(tblAiUsage 테이블)
			taskId = aiUsageService.createPlacementUsage(usage);
		} catch (RuntimeException e) {
			deleteRoomImage(requestKey);
			throw e;
		}

		// 5. 비동기 처리
		PlacementTask task = new PlacementTask(taskId, 
											requestKey, 
											roomImagePath, 
											orientation, 
											calibration, 
											floorPoints,
											option, 
											request.getSpaceWidth(), 
											request.getSpaceDepth(), 
											request.getSpaceHeight(), 
											System.nanoTime());
		
		taskExecutor.execute(() -> runPlacementTask(task));

		VirtualPlacementStatusDto response = new VirtualPlacementStatusDto();
		response.setRequestKey(requestKey);
		response.setStatus(AiUsageStatus.PENDING.name());
		return response;
	}

	
	// 사용자 입력값(방 정보) 검증 후 FloorPoint로 묶어서 반환
	// 바닥 네 점의 사진 비율 좌표(0~1) 8개
	// 순서: 뒤 왼쪽(x, y), 뒤 오른쪽(x, y), 앞 오른쪽(x, y), 앞 왼쪽(x, y)
	private List<FloorPoint> toFloorPoints(List<Double> values) {
		
		if (values == null || values.size() != 8) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "floorPoints", "바닥 네 점을 모두 찍어 주세요.");
		}
		
		List<FloorPoint> points = new ArrayList<>();
		
		for (int i = 0; i < 8; i += 2) {
			Double x = values.get(i);
			Double y = values.get(i + 1);
			if (x == null 
					|| y == null 
					|| !Double.isFinite(x) 
					|| !Double.isFinite(y) 
					|| x < 0 
					|| x > 1 
					|| y < 0
					|| y > 1) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "floorPoints", "바닥 점은 사진 안에 있어야 합니다.");
			}
			points.add(new FloorPoint(x, y));
		}
		return points;
	}

	// 헤더만 읽어 크기를 확인하고, 회전을 적용한 화면 기준 크기를 돌려줌
	private Dimension readDisplaySize(Path file, int orientation) {
		
		// 이미지 스트림 생성
		try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
			
			if (input == null) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "사진 파일을 읽을 수 없습니다.");
			}
			
			// 스트림을 통한 파일 헤더를 읽어 이미지 리더기 목록 선택
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			
			if (!readers.hasNext()) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "사진 파일을 읽을 수 없습니다.");
			}
			
			ImageReader reader = readers.next();
			int width;
			int height;
			
			try {
				// 리더기에 스트림 연결
				// 두번째 인자 seekForwardOnly true: 1회성 앞으로 읽기. 뒤로 가기 X 
				// 세번째 인자 ignoreMetadata true: 메타데이터 무시. 앞에서 이미 메타데이터 써서 필요없음
				reader.setInput(input, true, true);
				width = reader.getWidth(0);
				height = reader.getHeight(0);
			} finally {
				reader.dispose();
			}
			
			if (Math.min(width, height) < MIN_SHORT_SIDE) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "사진의 짧은 변이 518픽셀 이상이어야 합니다.");
			}
			
			if ((long) width * height > MAX_PIXELS) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "사진 해상도가 너무 큽니다. (최대 5천만 화소)");
			}
			
			// 6(시계 방향 90도 회전), 8(반시계 방향 90도 회전)
			boolean swap = orientation == 6 || orientation == 8;
			
			// 누워진 이미지인 경우 가로 세로 길이 반대로 적용
			return swap ? new Dimension(height, width) : new Dimension(width, height);
		} catch (IOException e) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "사진 파일을 읽을 수 없습니다.");
		}
	}


	// 가상 배치 작업 진행
	private void runPlacementTask(PlacementTask t) {
		
//		long startedAt = System.nanoTime(); // 7단계 생략 판단용
		
		try {	
			//작업 상태 PROCESSING 업데이트(성공 시 true)
			if (!aiUsageService.updateStatus(t.taskId(), AiUsageStatus.PROCESSING)) {
				deleteTempFiles(t.taskId(), t.requestKey());
				return;
			}

			BufferedImage image = ImageIO.read(t.roomImagePath().toFile());
			if (image == null) {
				throw new IllegalStateException("방 사진을 읽지 못했습니다.");
			}
			
			// 사진 orientation값 통한 회전
			image = applyOrientation(image, t.orientation());
			// 종횡비
			double aspect = (double) image.getHeight() / image.getWidth();

			// 깊이 추정 (CALL 행 기록)
			LocalDateTime callStartedAt = LocalDateTime.now(SEOUL);
			DepthMap depth;
			try {
				// 방 사진 깊이 추정
				depth = depthClient.estimate(image);
			} catch (RuntimeException e) {
				// 실패 시 db 기록
				recordCall(t.taskId(), callStartedAt, AiUsageStatus.FAILED, e);
				throw e;
			}
			recordCall(t.taskId(), callStartedAt, AiUsageStatus.COMPLETED, null);

			// 바닥 기준으로 깊이를 mm로 변환. 바닥이 거의 안 보이면 사용자 안내로 실패 처리
			Calibration cal = t.calibration();
			DepthScale scale;
			try {
				//깊이 추정 값인 거리(d) = 1000 * a / (d − b)의 a, b 계산
				scale = floorCalibrator.fitDepthScale(depth, t.floorPoints(), cal.pose(), aspect, cal.horizontalFovDeg());
			} catch (IllegalArgumentException e) {
				aiUsageService.fail(t.taskId(), INVALID_SPACE, e.getMessage());
				deleteTempFiles(t.taskId(), t.requestKey());
				return;
			}
			// 깊이 지도 픽셀을 카메라와의 거리로 변환
//			float[] mm = floorCalibrator.toMetricDepth(depth, scale);
//
//			// 깊이 경계 검출 실패는 결과 전체를 실패시키지 않음 (COMPLETED 유지)
//			DepthEdges edges = detectEdges(t.taskId(), mm, depth.width(), depth.height());
//			float[] sendMm = edges != null ? edges.depthMm() : mm;   // 정리된 깊이를 보내야 프론트 메시와 서버 판단이 같아진다
//			
//			// 4. 평면 검출
//			PlaneSegmentation planes = detectPlanes(t.taskId(), edges, cal.pose(), aspect, cal.horizontalFovDeg());
//			
//			
//			// 5·6. 공간 구조 판단 + 복원 영역 계산 (실패하면 null → restored=false, 결과는 COMPLETED 유지)
//			RestoreArea restore = calculateRestore(t, edges, planes, aspect);
//			
//			// 7. 복원 이미지 (실패하거나 시간이 부족하면 null → restored=false, 결과는 COMPLETED 유지)
//			String restoreImage = composeRestoreImage(t, image, restore, startedAt);
			
			// 결과 파일 저장 
//			saveResult(t.taskId(), buildResult(t, image, aspect, depth, sendMm, edges, restore, restoreImage));
			
			// 깊이 지도 픽셀을 카메라와의 거리로 변환
			float[] mm = floorCalibrator.toMetricDepth(depth, scale);
			
			// 3. 방 메시: ai-server(3D Photo Inpainting)에 사진과 깊이를 보내 GLB를 받는다
			// 실패하거나 시간이 부족하면 roomUrl = null로 완료 처리 (프론트는 깊이 지도로 사진 메시를 그림)
			boolean roomSaved = createRoomMesh(t, image, aspect, depth, mm);
			
			// 결과 파일 저장
			saveResult(t.taskId(), buildResult(t, image, aspect, depth, mm, roomSaved ? roomUrl(t.requestKey()) : null));
			deleteRoomImage(t.requestKey()); // 결과에는 사진이 필요 없으므로 바로 삭제

			if (!aiUsageService.updateStatus(t.taskId(), AiUsageStatus.COMPLETED)) {
				deleteTempFiles(t.taskId(), t.requestKey());
			}
		} catch (Exception e) {
			log.error("가상 배치 처리 실패. aiUsageId={}", t.taskId(), e);
			aiUsageService.fail(t.taskId(), "runPlacementTask: " + e.getClass().getSimpleName(), e.getMessage());
			deleteTempFiles(t.taskId(), t.requestKey());
		}
	}

	private void recordCall(Long taskId, LocalDateTime startedAt, AiUsageStatus status, Exception error) {
		try {
			aiUsageService.saveCall(taskId, startedAt, null, null, status,
					error == null ? null : error.getClass().getSimpleName(), error == null ? null : error.getMessage());
		} catch (Exception e) {
			log.warn("배치 호출 기록 저장 실패. aiUsageId={}", taskId, e);
		}
	}

	// EXIF 회전 적용 (3 = 180°, 6 = 시계 방향 90°, 8 = 반시계 방향 90°)
	private BufferedImage applyOrientation(BufferedImage src, int orientation) {
		int turns = switch (orientation) {
		case 6 -> 1;
		case 3 -> 2;
		case 8 -> 3;
		default -> 0;
		};
		if (turns == 0) {
			return src;
		}
		int w = src.getWidth();
		int h = src.getHeight();
		boolean swap = turns % 2 == 1;
		BufferedImage dst = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
		AffineTransform t = new AffineTransform();
		if (turns == 1) {
			t.translate(h, 0);
			t.rotate(Math.PI / 2);
		} else if (turns == 2) {
			t.translate(w, h);
			t.rotate(Math.PI);
		} else {
			t.translate(0, w);
			t.rotate(-Math.PI / 2);
		}
		Graphics2D g = dst.createGraphics();
		g.drawImage(src, t, null);
		g.dispose();
		return dst;
	}

	private VirtualPlacementResultDto buildResult(
										PlacementTask t, 
										BufferedImage image, 
										double aspect, 
										DepthMap depth,
										float[] mm, 
//										DepthEdges edges, 
//										RestoreArea restore,
//										String restoreImage,
										String roomUrl) {
		
		Calibration cal = t.calibration();
		FloorPose pose = cal.pose();
		double tanHalf = Math.tan(Math.toRadians(cal.horizontalFovDeg()) / 2);
		double verticalFov = Math.toDegrees(2 * Math.atan(tanHalf * aspect));

		// 가구 바닥면 중심 = 공간 바닥 사각형의 중심
		Vec3 center = pose.origin().add(pose.widthAxis().scale(t.spaceWidth().doubleValue() / 2))
				.add(pose.depthAxis().scale(t.spaceDepth().doubleValue() / 2));
		VirtualPlacementOptionDto o = t.option();

		return new VirtualPlacementResultDto(
					new ImageInfo(
							image.getWidth(), 
							image.getHeight()),
					new CameraInfo(
							cal.horizontalFovDeg(), 
							verticalFov, 
							cal.fovFromExif()),
					new FloorInfo(
							toThree(pose.origin()), 
							toThree(pose.widthAxis()), 
							toThree(pose.depthAxis()),
							toThree(pose.up()), 
							pose.cameraHeight()),
					new SpaceInfo(
							t.spaceWidth(), 
							t.spaceDepth(), 
							t.spaceHeight()), 
					new FurnitureInfo(
							o.getOptionId(),
							o.getProductName(), 
							o.getWidthMm(), 
							o.getDepthMm(), 
							o.getHeightMm(), 
							toThree(center),
							o.getModelUrl()),
					encodeDepth(depth, mm),
//					encodeEdges(edges),
					new ViewInfo(maxYawDeg, maxPitchDeg),
//					encodeRestoration(depth, restore, restoreImage));
					roomUrl);
	}

	// 카메라 좌표(x 오른쪽, y 아래, z 앞) → Three.js 좌표(x 오른쪽, y 위, z 카메라 쪽)
	private double[] toThree(Vec3 v) {
		return new double[] { v.x(), -v.y(), -v.z() };
	}

	private DepthInfo encodeDepth(DepthMap depth, float[] mm) {
		ByteBuffer buffer = ByteBuffer.allocate(mm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
		for (float v : mm) {
			buffer.putShort((short) Math.round(v)); // 100~20000mm → 16비트 범위 안
		}
		return new DepthInfo(depth.width(), depth.height(), "uint16-le-mm",
				Base64.getEncoder().encodeToString(buffer.array()));
	}

	private void saveResult(Long taskId, VirtualPlacementResultDto result) throws IOException {
		Files.createDirectories(placementTempDir);
		Path temp = Files.createTempFile(placementTempDir, "result-", ".tmp");
		try {
			Files.write(temp, jsonMapper.writeValueAsBytes(result));
			Files.move(temp, resultPath(taskId), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(temp);
			throw e;
		}
	}

	@Transactional
	public VirtualPlacementStatusDto getStatus(Long memberId, String requestKey) {
		
		AiUsageEntity usage = aiUsageService.getRequest(memberId, requestKey, AiFeatureType.FURNITURE_PLACEMENT);
		
		String status = usage.getRequestStatus();
		
		boolean inProgress = AiUsageStatus.PENDING.name().equals(status)
				|| AiUsageStatus.PROCESSING.name().equals(status);

		VirtualPlacementStatusDto response = new VirtualPlacementStatusDto();
		
		response.setRequestKey(requestKey);

		// 처리 상태 확인
		if (inProgress && usage.getRequestedAt().plusSeconds(VIRTUAL_TIMEOUT_SECONDS).isBefore(LocalDateTime.now(SEOUL))) {
			aiUsageService.fail(usage.getAiUsageId(), "TIMEOUT", "120초 안에 처리되지 않았습니다. 다시 시도해 주세요.");
			deleteTempFiles(usage.getAiUsageId(), requestKey);
			response.setStatus(AiUsageStatus.FAILED.name());
			response.setMessage("120초 안에 처리되지 않았습니다. 다시 시도해 주세요.");
			return response;
		}

		response.setStatus(status);
		
		if (AiUsageStatus.COMPLETED.name().equals(status)) {
			response.setResultUrl("/api/placements/" + requestKey + "/result");
		} else if (AiUsageStatus.FAILED.name().equals(status)) {
			response.setMessage(failureMessage(usage));
		}
		
		return response;
	}

	// 사용자에게 보여도 되는 문구만 그대로 전달하고, 내부 오류는 일반 문구로
	private String failureMessage(AiUsageEntity usage) {
		if (INVALID_SPACE.equals(usage.getErrorCode()) || "TIMEOUT".equals(usage.getErrorCode())) {
			return usage.getErrorMessage();
		}
		return "배치 결과를 만들지 못했습니다. 다시 시도해 주세요.";
	}

	public byte[] getResult(Long memberId, String requestKey) {
		
		AiUsageEntity usage = aiUsageService.getRequest(memberId, requestKey, AiFeatureType.FURNITURE_PLACEMENT);
		
		if (!AiUsageStatus.COMPLETED.name().equals(usage.getRequestStatus())) {
			throw new BusinessException(ErrorCode.PLACEMENT_RESULT_NOT_READY);
		}
		
		byte[] json;
		
		try {
			json = Files.readAllBytes(resultPath(usage.getAiUsageId()));
		} catch (NoSuchFileException e) {
			throw new BusinessException(ErrorCode.AI_RESULT_GONE);
		} catch (IOException e) {
			throw new UncheckedIOException("배치 결과를 읽지 못했습니다.", e);
		}
		
		// 응답 후 삭제 처리
//		deleteTempFiles(usage.getAiUsageId(), requestKey);
		
		// 응답 후 결과 JSON만 삭제 (방 메시 GLB는 /room으로 받아 갈 때 삭제)
		deletePathFiles(resultPath(usage.getAiUsageId()), usage.getAiUsageId());
		deleteRoomImage(requestKey);
		
		return json;
	}
	
	// 방 메시 GLB 조회
	public byte[] getRoom(Long memberId, String requestKey) {
		
		AiUsageEntity usage = aiUsageService.getRequest(memberId, requestKey, AiFeatureType.FURNITURE_PLACEMENT);
		
		if (!AiUsageStatus.COMPLETED.name().equals(usage.getRequestStatus())) {
			throw new BusinessException(ErrorCode.PLACEMENT_RESULT_NOT_READY);
		}
		
		byte[] glb;
		
		try {
			glb = Files.readAllBytes(roomPath(usage.getAiUsageId()));
		} catch (NoSuchFileException e) {
			// 이미 받아 갔거나, 방 메시 없이 완료된 작업
			throw new BusinessException(ErrorCode.AI_RESULT_GONE);
		} catch (IOException e) {
			throw new UncheckedIOException("방 메시를 읽지 못했습니다.", e);
		}
		
		deletePathFiles(roomPath(usage.getAiUsageId()), usage.getAiUsageId());
		
		return glb;
	}

	private void deleteRoomImage(String requestKey) {
		try (DirectoryStream<Path> files = Files.newDirectoryStream(placementTempDir, "room-" + requestKey + ".*")) {
			for (Path file : files) {
				Files.deleteIfExists(file);
			}
		} catch (IOException e) {
			log.warn("방 사진 삭제 실패. requestKey={}", requestKey, e);
		}
	}

	
	// 실패·시간 초과 시 이 작업의 임시 파일 전부 삭제
	private void deleteTempFiles(Long aiUsageId, String requestKey) {
//		try {
//			Files.deleteIfExists(resultPath(aiUsageId));
//		} catch (IOException e) {
//			log.warn("배치 결과 파일 삭제 실패. aiUsageId={}", aiUsageId, e);
//		}
//		deleteRoomImage(requestKey);
		deletePathFiles(resultPath(aiUsageId), aiUsageId);
		deletePathFiles(roomPath(aiUsageId), aiUsageId);
		deleteRoomImage(requestKey);
	}
	
	private void deletePathFiles(Path file, Long aiUsageId) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException e) {
			log.warn("배치 임시 파일 삭제 실패. aiUsageId={}, file={}", aiUsageId, file.getFileName(), e);
		}
	}

	private Path resultPath(Long aiUsageId) {
		return placementTempDir.resolve("result-" + aiUsageId + ".json");
	}
	
	// 방 사진(room-요청키.*) 삭제 패턴과 겹치지 않게 mesh- 로 시작
	private Path roomPath(Long aiUsageId) {
		return placementTempDir.resolve("mesh-" + aiUsageId + ".glb");
	}
	
	private String roomUrl(String requestKey) {
		return "/api/placements/" + requestKey + "/room";
	}
	
	private Path saveValidatedRoomImage(MultipartFile file, String requestKey) {

		// 1. 이미지 존재 및 용량 확인
		if (file == null || file.isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "방 사진을 첨부해 주세요.");
		}

		if (file.getSize() > MAX_ROOM_IMAGE_BYTES) {
			throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
		}

		// 2. 확장자 확인
		String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());

		if (extension == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "사진 파일에 확장자가 필요합니다.");
		}

		extension = extension.toLowerCase(Locale.ROOT);
		String expectedMime = IMAGE_MIME_TYPES.get(extension);

		if (expectedMime == null || !expectedMime.equalsIgnoreCase(file.getContentType())) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "roomImage", "JPG, JPEG, PNG, WEBP 형식의 사진을 첨부해 주세요.");
		}

		// 3. 파일 임시 저장
		try {
			Files.createDirectories(placementTempDir);
			Path savedPath = placementTempDir.resolve("room-" + requestKey + "." + extension);

			try (InputStream input = file.getInputStream()) {
				Files.copy(input, savedPath);
			} catch (IOException e) {
				Files.deleteIfExists(savedPath);
				throw e;
			}

			return savedPath;
		} catch (IOException e) {
			throw new UncheckedIOException("방 사진을 임시 저장하지 못했습니다.", e);
		}

	}
	
	// 깊이가 갑자기 끊기는 곳(ex 사진 속 기둥 뒤 공간같은 부분)을 찾는 메서드
//	private DepthEdges detectEdges(Long taskId, float[] mm, int width, int height) {
//		try {
//			return depthEdgeDetector.detect(mm, width, height);
//		} catch (RuntimeException e) {
//			log.warn("깊이 경계 검출 실패. aiUsageId={}", taskId, e);
//			return null;
//		}
//	}
	
	// 4. 평면 검출: 벽·바닥·기둥 등 평면을 찾아 픽셀마다 어느 평면인지 표시 (5. 공간 구조 판단, 6. 복원 영역 계산에서 사용)
	// 실패해도 배치 결과 전체는 COMPLETED로 유지하고, null을 돌려 이후 복원 단계를 건너뛰게 한다
//	private PlaneSegmentation detectPlanes(
//									Long taskId, 
//									DepthEdges edges, 
//									FloorPose pose, 
//									double aspect,
//									double horizontalFovDeg) {
//		
//		// 깊이 경계 검출 실패했으면 평면 조각을 나눌 기준(끊김 표시)이 없으므로 건너뜀
//		if (edges == null) {
//			return null;
//		}
//		try {
//			// edges: 정리된 깊이 + 끊김 표시, pose: 전에 보정한 바닥 자세(바닥 평면으로 사용)
//			// aspect, horizontalFovDeg: 픽셀을 3D 점으로 바꿀 때 필요한 사진 비율과 화각
//			PlaneSegmentation seg = planeDetector.detect(edges, pose, aspect, horizontalFovDeg);
//			log.info("평면 검출. aiUsageId={}, planes={}", taskId,
//					seg.planes().stream().map(p -> p.id() + ":" + p.type() + "/" + p.pixels()).toList());
//			return seg;
//		} catch (RuntimeException e) {
//			log.warn("평면 검출 실패. aiUsageId={}", taskId, e);
//			return null;
//		}
//	}
	
	// 5~6. 복원 영역: 시점 회전 범위에서 드러나는 가려진 곳을 보이는 평면 연장으로 채운 깊이를 계산
	// 경계 검출이나 평면 검출이 실패했거나 계산 중 오류가 나면 null → 결과는 COMPLETED, restored=false
//	private RestoreArea calculateRestore(
//									PlacementTask t, 
//									DepthEdges edges, 
//									PlaneSegmentation planes, 
//									double aspect) {
//		
//		if (edges == null || planes == null) {
//			return null;
//		}
//			
//		Calibration cal = t.calibration();
//			
//		try {
//			RestoreArea area = restoreAreaCalculator.calculate(
//														edges, 
//														planes, 
//															cal.pose(),
//														t.spaceWidth().doubleValue(), 
//														t.spaceDepth().doubleValue(), 
//														aspect, 
//														cal.horizontalFovDeg(),
//														maxYawDeg, 
//														maxPitchDeg);
//			
//			log.info("복원 영역. aiUsageId={}, pixels={}, planes={}", t.taskId(), area.pixels(),
//					area.planes().stream().map(p -> p.id() + ":" + p.type()).toList());
//			
//			return area;
//			
//		} catch (RuntimeException e) {
//			log.warn("복원 영역 계산 실패. aiUsageId={}", t.taskId(), e);
//			return null;
//		}
//	}
		
		
	// 복원 영역 → 결과 JSON. 복원 깊이는 사진 깊이 지도와 같은 형식으로 보낸다 (프론트가 같은 메시 함수로 그림)
	// 복원 이미지는 LaMa 단계 전까지 null (프론트는 이미지가 없으면 복원 메시를 그리지 않음)
//	private RestorationInfo encodeRestoration(DepthMap depth, RestoreArea area, String image) {
//		
//		if (area == null || area.pixels() == 0 || image == null) {
//			return new RestorationInfo(false, null, null);
//		}
//		
//		return new RestorationInfo(true, encodeDepth(depth, area.depthMm()), image);
//	}
	
	
	// 7. 복원 이미지: 복원 영역을 LaMa로 채운 JPEG data URL
	// 복원 영역이 없거나, 이미 오래 걸렸거나, 생성 중 오류가 나면 null
//	private String composeRestoreImage(PlacementTask t, BufferedImage image, RestoreArea restore, long startedAt) {
//		
//		if (restore == null || restore.pixels() == 0) {
//			return null;
//		}
//		
//		long elapsedSeconds = (System.nanoTime() - startedAt) / 1_000_000_000L;
//		
//		if (elapsedSeconds > RESTORE_IMAGE_SKIP_SECONDS) {
//			log.warn("복원 이미지 생략(시간 부족). aiUsageId={}, elapsed={}s", t.taskId(), elapsedSeconds);
//			return null;
//		}
//		
//		try {
//			long begin = System.nanoTime();
//			String dataUrl = restoreImageComposer.compose(image, restore);
//			
//			log.info("복원 이미지. aiUsageId={}, ms={}, kb={}", t.taskId(), (System.nanoTime() - begin) / 1_000_000,
//					dataUrl.length() / 1024);
//			
//			return dataUrl;
//			
//		} catch (RuntimeException e) {
//			log.warn("복원 이미지 생성 실패. aiUsageId={}", t.taskId(), e);
//			return null;
//		}
//	}

//	private EdgeInfo encodeEdges(DepthEdges edges) {
//		if (edges == null) {
//			return null;
//		}
//		byte[] cuts = edges.cuts();
//		byte[] packed = new byte[(cuts.length + 3) / 4];
//		for (int i = 0; i < cuts.length; i++) {
//			packed[i >> 2] |= (byte) ((cuts[i] & 3) << ((i & 3) * 2));
//		}
//		return new EdgeInfo("2bit-right-down", Base64.getEncoder().encodeToString(packed),
//				edges.jumpRatio(), edges.cutCount());
//	}
	
	// 3. 방 메시 생성: 성공하면 GLB를 임시 저장하고 true, 실패·시간 부족이면 false (작업은 계속 진행)
	private boolean createRoomMesh(PlacementTask t, BufferedImage image, double aspect, DepthMap depth, float[] mm) {

		if (!placementClient.enabled()) {
			log.warn("방 메시 서버 설정이 없어 생략. aiUsageId={}", t.taskId());
			return false;
		}

		// 마감 = 요청 접수 + 120초 - 결과 저장 여유
		long deadline = t.acceptedAt() + TimeUnit.SECONDS.toNanos(VIRTUAL_TIMEOUT_SECONDS - roomMarginSeconds);
		LocalDateTime callStartedAt = LocalDateTime.now(SEOUL);

		try {
			// ai-server 입력: 줄인 사진(JPEG) + 그 사진 크기로 만든 결과 JSON (roomUrl은 아직 없음)
			BufferedImage sendImage = shrink(image, SEND_IMAGE_LONG_SIDE);
			byte[] jpeg = toJpeg(sendImage);
			byte[] input = jsonMapper.writeValueAsBytes(buildResult(t, sendImage, aspect, depth, mm, null));

			long begin = System.nanoTime();
			byte[] glb = placementClient.createRoomMesh(jpeg, input, deadline);
			saveRoom(t.taskId(), glb);

			recordCall(t.taskId(), callStartedAt, AiUsageStatus.COMPLETED, null);
			log.info("방 메시. aiUsageId={}, ms={}, kb={}", t.taskId(), (System.nanoTime() - begin) / 1_000_000,
					glb.length / 1024);
			return true;

		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			recordCall(t.taskId(), callStartedAt, AiUsageStatus.FAILED, e);
			deletePathFiles(roomPath(t.taskId()), t.taskId());
			return false;
		} catch (Exception e) {
			log.warn("방 메시 생성 실패. aiUsageId={}", t.taskId(), e);
			recordCall(t.taskId(), callStartedAt, AiUsageStatus.FAILED, e);
			deletePathFiles(roomPath(t.taskId()), t.taskId());
			return false;
		}
	}

	// 긴 변이 maxSide보다 크면 비율을 유지해 줄임 (투명 픽셀이 있어도 JPEG로 저장되도록 RGB로 그림)
	private BufferedImage shrink(BufferedImage src, int maxSide) {

		double k = Math.min(1.0, (double) maxSide / Math.max(src.getWidth(), src.getHeight()));
		int w = Math.max(1, (int) Math.round(src.getWidth() * k));
		int h = Math.max(1, (int) Math.round(src.getHeight() * k));

		if (k == 1.0 && src.getType() == BufferedImage.TYPE_INT_RGB) {
			return src;
		}

		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		try {
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(src, 0, 0, w, h, java.awt.Color.WHITE, null);
		} finally {
			g.dispose();
		}
		return out;
	}

	private byte[] toJpeg(BufferedImage image) throws IOException {

		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(SEND_JPEG_QUALITY);
			writer.setOutput(stream);
			writer.write(null, new IIOImage(image, null, null), param);
		} finally {
			writer.dispose();
		}
		return out.toByteArray();
	}

	// 결과 JSON과 같은 방식으로 임시 파일에 쓴 뒤 이름 변경
	private void saveRoom(Long taskId, byte[] glb) throws IOException {
		Files.createDirectories(placementTempDir);
		Path temp = Files.createTempFile(placementTempDir, "mesh-", ".tmp");
		try {
			Files.write(temp, glb);
			Files.move(temp, roomPath(taskId), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(temp);
			throw e;
		}
	}
}
