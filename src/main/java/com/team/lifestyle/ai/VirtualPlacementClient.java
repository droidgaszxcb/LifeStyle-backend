package com.team.lifestyle.ai;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

// 방 메시 생성 서버(ai-server, 3D Photo Inpainting) 호출
// 보내는 것: 회전을 적용한 방 사진(JPEG) + 깊이·화각·바닥·공간이 든 배치 결과 JSON
// 받는 것: 방 메시 GLB (단위 m, 정점 색 A = 255면 원본 사진에 있던 점)
@Component
public class VirtualPlacementClient {

	private static final int MAX_GLB_BYTES = 64 * 1024 * 1024; // 비정상 응답 방지용 상한
	private static final String API_KEY_HEADER = "X-Api-Key";

	private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
	private final Semaphore slot = new Semaphore(1, true); // ai-server는 한 번에 하나만 처리하므로 순서대로 보냄
	private final String baseUrl;
	private final String token;
	private final long minNanos;

	// minSeconds: ai-server에 최소한 남겨 줄 처리 시간. 이보다 적게 남으면 호출하지 않음
	public VirtualPlacementClient(
			@Value("${app.placement.ai-server-url}") String baseUrl,
			@Value("${app.placement.ai-server-token}") String token,
			@Value("${app.placement.room-min-seconds}") long minSeconds) {

		this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
		this.token = token;
		this.minNanos = TimeUnit.SECONDS.toNanos(minSeconds);
	}

	// 주소와 키가 모두 설정되어 있어야 호출함 (없으면 방 메시 없이 결과를 만든다)
	public boolean enabled() {
		return StringUtils.hasText(baseUrl) && StringUtils.hasText(token);
	}

	// deadlineNanos: System.nanoTime() 기준 마감 시각. 그때까지 응답이 없으면 예외
	public byte[] createRoomMesh(byte[] jpeg, byte[] resultJson, long deadlineNanos) throws InterruptedException {

		// 앞 요청이 끝나기를 기다리되, 최소 처리 시간을 남기지 못하면 포기
		long waitNanos = deadlineNanos - minNanos - System.nanoTime();
		if (waitNanos <= 0 || !slot.tryAcquire(waitNanos, TimeUnit.NANOSECONDS)) {
			throw new IllegalStateException("방 메시 서버 대기 시간이 부족합니다.");
		}

		try {
			// 응답 대기 시간 = 마감까지 남은 시간 (요청마다 다르므로 매번 만든다)
			long remaining = deadlineNanos - System.nanoTime();
			if (remaining < minNanos) {
				throw new IllegalStateException("방 메시 처리 시간이 부족합니다.");
			}
			JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
			factory.setReadTimeout(Duration.ofNanos(remaining));

			// multipart 파일 필드 2개 (ai-server /api/restore 형식)
			MultipartBodyBuilder body = new MultipartBodyBuilder();
			body.part("image", new ByteArrayResource(jpeg)).filename("room.jpg").contentType(MediaType.IMAGE_JPEG);
			body.part("result", new ByteArrayResource(resultJson)).filename("result.json")
					.contentType(MediaType.APPLICATION_JSON);

			// 4xx·5xx는 RestClientResponseException, 시간 초과·연결 실패는 ResourceAccessException
			byte[] glb = RestClient.builder().requestFactory(factory).build()
					.post()
					.uri(baseUrl + "/api/restore")
					.header(API_KEY_HEADER, token)
					.contentType(MediaType.MULTIPART_FORM_DATA)
					.body(body.build())
					.retrieve()
					.body(byte[].class);

			// GLB 파일인지 확인 (앞 4바이트 "glTF")
			if (glb == null || glb.length < 20 || glb.length > MAX_GLB_BYTES
					|| glb[0] != 'g' || glb[1] != 'l' || glb[2] != 'T' || glb[3] != 'F') {
				throw new IllegalStateException("방 메시 응답이 GLB 형식이 아닙니다.");
			}
			return glb;
		} finally {
			slot.release();
		}
	}
}