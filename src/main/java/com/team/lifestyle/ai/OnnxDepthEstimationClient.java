package com.team.lifestyle.ai;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;

@Component
public class OnnxDepthEstimationClient implements DepthEstimationClient{

	// depth-anything 모델 실행 시 넣어야 할 값 이름
	private static final String INPUT_NAME = "pixel_values";
    private static final int TARGET_SIZE = 518;
    private static final int MULTIPLE = 14;
    // 출처: onnx-community/depth-anything-v2-small 의 preprocessor_config.json (image_mean / image_std)
    private static final float[] MEAN = {0.485f, 0.456f, 0.406f};
    private static final float[] STD = {0.229f, 0.224f, 0.225f};
    
    // 
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final String modelPath;
    private OrtSession session;
    
    public OnnxDepthEstimationClient(@Value("${app.placement.depth-model-path}") String modelPath) {
        this.modelPath = modelPath;
    }
    
    
    // 사진 깊이 추정
    @Override
    public DepthMap estimate(BufferedImage image) {
    	// 깊이 추정(Depth Anything) 방식이 이미지를 14x14 조각으로 나눠서 처리해서 미리 리사이징
        BufferedImage resized = resize(image);
        int w = resized.getWidth();
        int h = resized.getHeight();

        // 입력 텐서 [장수 1, RGB 3채널, 높이, 너비]: 픽셀을 R 전체, G 전체, B 전체 순서로 펼치고 정규화한 값
        try (OnnxTensor input = OnnxTensor.createTensor(env, FloatBuffer.wrap(toInput(resized)), new long[]{1, 3, h, w});
             OrtSession.Result result = getSession().run(Map.of(INPUT_NAME, input))) {

        	// 출력 predicted_depth: [장수 1, 높이, 너비] -> 픽셀마다 깊이 값 1개
            OnnxTensor output = (OnnxTensor) result.get(0);
            long[] shape = output.getInfo().getShape(); // [1, 높이, 너비]
            int outH = (int) shape[1];
            int outW = (int) shape[2];

            // 결과를 배열로 복사
            float[] values = new float[outH * outW];
            output.getFloatBuffer().get(values);
            return new DepthMap(outW, outH, values);
        } catch (OrtException e) {
            throw new IllegalStateException("깊이 추정에 실패했습니다.", e);
        }
    }
    
    // 처음 호출될 때 한 번만 모델을 연다
    private synchronized OrtSession getSession() throws OrtException {
    	
        if (session == null) {
            if (!Files.exists(Path.of(modelPath))) {
                throw new IllegalStateException("깊이 모델 파일이 없습니다: " + modelPath);
            }
            
            session = env.createSession(modelPath, new OrtSession.SessionOptions());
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

    // 짧은 변을 518 기준으로 비율 유지, 가로·세로를 14의 배수로(깊이 추정 방식이 14x14 단위로 조각내서 진행해서 맞추는게 좋음)
    private BufferedImage resize(BufferedImage src) {
    	// 짧은 변을 518로 줄였을 떄의 비율
        double scale = (double) TARGET_SIZE / Math.min(src.getWidth(), src.getHeight());
        int w = toMultiple(src.getWidth() * scale);
        int h = toMultiple(src.getHeight() * scale);

        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return dst;
    }

    private int toMultiple(double value) {
        return Math.max(MULTIPLE, (int) Math.round(value / MULTIPLE) * MULTIPLE);
    }

    // RGB 픽셀 -> [3, 높이, 너비] 순서의 정규화된 float 배열
    // 이미지 RPG 픽셀을 CHW 방식 (채널별 저장 RRR GGG BBB 이렇게)으로 정규하하는 메서드
    private float[] toInput(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int[] rgb = img.getRGB(0, 0, w, h, null, 0, w);
        int plane = w * h;
        float[] data = new float[3 * plane];

        // 픽셀마다 RGB를 꺼내 정규화한 뒤 CHW 순서로 배치
        // 정규화: 값 = (픽셀 / 255 − MEAN[채널]) / STD[채널]
        for (int i = 0; i < plane; i++) {
            int p = rgb[i];
            data[i]             = (((p >> 16) & 0xFF) / 255f - MEAN[0]) / STD[0]; // R
            data[plane + i]     = (((p >> 8) & 0xFF) / 255f - MEAN[1]) / STD[1];  // G
            data[2 * plane + i] = ((p & 0xFF) / 255f - MEAN[2]) / STD[2];         // B
        }
        return data;
    }

}
