package com.team.lifestyle.ai;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

//Depth Anything ONNX 모델 입출력 정보 확인용 테스트
public class DepthModelInfoTest {

	private static final Path MODEL_PATH = Path.of("C:/lifestyle/models/depth-anything-v2-small.onnx");

	// 모델 파일 열어서 입출력 이름, 텐서 형태 출력
	@Test
	void printModelInputOutput() throws Exception {
		// 모델 파일이 없는 PC에서는 실패가 아니라 건너뜀
		assumeTrue(Files.exists(MODEL_PATH), "모델 파일 없음: " + MODEL_PATH);

		// 모델을 불러와 세션 생성
		OrtEnvironment env = OrtEnvironment.getEnvironment();
		try (OrtSession session = env.createSession(MODEL_PATH.toString(), new OrtSession.SessionOptions())) {
			System.out.println("입력: " + session.getInputInfo()); // depth anything 입력 변수
			System.out.println("출력: " + session.getOutputInfo()); // depth anything 출력 변수
		}
	}
}
