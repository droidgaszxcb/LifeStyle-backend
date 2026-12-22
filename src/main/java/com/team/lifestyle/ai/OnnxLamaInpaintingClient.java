package com.team.lifestyle.ai;

import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;

// LaMa(lama_fp32.onnx)로 가려진 곳 채우기
// 입력 이미지 크기 512x512 고정
@Component
public class OnnxLamaInpaintingClient implements InpaintingClient {

	private static final int SIZE = 512; // 모델 입력 크기 (lama 모델 고정값이라 건들지 말 것)
	private static final String IMAGE_INPUT = "image";
	private static final String MASK_INPUT = "mask";

	private final OrtEnvironment env = OrtEnvironment.getEnvironment();
	private final String modelPath;
	private final int threads;
	private OrtSession session;

// threads: 모델 1회 실행에 쓸 CPU 스레드 수 (0이면 onnxruntime 기본값 = 코어 수)
	public OnnxLamaInpaintingClient(
			@Value("${app.placement.lama-model-path}") String modelPath,
			@Value("${app.placement.lama-threads}") int threads) {

		this.modelPath = modelPath;
		this.threads = threads;
	}

	@Override
	public int maxSize() {
		return SIZE;
	}

	@Override
	public BufferedImage inpaint(BufferedImage image, boolean[] mask) {
		
		int w = image.getWidth();
		int h = image.getHeight();
		
		if (w > SIZE || h > SIZE || mask.length != w * h) {
			throw new IllegalArgumentException("입력 크기가 맞지 않습니다: " + w + "x" + h);
		}

		int[] rgb = image.getRGB(0, 0, w, h, null, 0, w);
		int plane = SIZE * SIZE;
		float[] imageData = new float[3 * plane];
		float[] maskData = new float[plane];

		// 512x512로 채우기: 사진 밖 칸은 가장자리 픽셀을 반복하고 마스크는 0 (채우지 않음)
		// 채울 곳은 원래 색을 0으로 지움 (가리던 물체의 색이 결과에 남지 않게)
		for (int y = 0; y < SIZE; y++) {
			
			for (int x = 0; x < SIZE; x++) {
				
				int sx = Math.min(x, w - 1);
				int sy = Math.min(y, h - 1);
				boolean fill = x < w && y < h && mask[y * w + x];
				int p = rgb[sy * w + sx];
				float keep = fill ? 0f : 1f;
				int i = y * SIZE + x;

				imageData[i] = ((p >> 16) & 0xFF) / 255f * keep; // R
				imageData[plane + i] = ((p >> 8) & 0xFF) / 255f * keep; // G
				imageData[2 * plane + i] = (p & 0xFF) / 255f * keep; // B
				maskData[i] = fill ? 1f : 0f;
			}
		}

		try (OnnxTensor imageTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(imageData), new long[] { 1, 3, SIZE, SIZE });
			OnnxTensor maskTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(maskData), new long[] { 1, 1, SIZE, SIZE });
			OrtSession.Result result = getSession().run(Map.of(IMAGE_INPUT, imageTensor, MASK_INPUT, maskTensor))) {

			// 출력은 이미 0~255 (255를 곱하지 않음)
			float[] out = new float[3 * plane];
			((OnnxTensor) result.get(0)).getFloatBuffer().get(out);

			// 사진 크기만큼만 잘라 이미지로
			BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			
			for (int y = 0; y < h; y++) {
				
				for (int x = 0; x < w; x++) {
					
					int i = y * SIZE + x;
					dst.setRGB(x, y,
							(toByte(out[i]) << 16) | (toByte(out[plane + i]) << 8) | toByte(out[2 * plane + i]));
				}
			}
			
			return dst;
			
		} catch (OrtException e) {
			throw new IllegalStateException("가려진 곳 채우기에 실패했습니다.", e);
		}
	}

	// 처음 호출될 때 한 번만 모델 열음
	private synchronized OrtSession getSession() throws OrtException {
		
		if (session == null) {
			
			if (!StringUtils.hasText(modelPath) || !Files.isRegularFile(Path.of(modelPath))) {
				throw new IllegalStateException("LaMa 모델 파일이 없습니다: " + modelPath);
			}
			
			OrtSession.SessionOptions options = new OrtSession.SessionOptions();
			
			options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); // 그래프 최적화 전부 적용
			
			if (threads > 0) {
				options.setIntraOpNumThreads(threads); // 고성능·효율 코어가 섞인 CPU는 전부 쓰면 오히려 느려짐
			}
			
			session = env.createSession(modelPath, options);
		}
		
		return session;
	}

	@PreDestroy
	public synchronized void close() throws OrtException {
		if (session != null) {
			session.close();
			session = null;
		}
	}

	private int toByte(float v) {
		return Math.max(0, Math.min(255, Math.round(v)));
	}
}
