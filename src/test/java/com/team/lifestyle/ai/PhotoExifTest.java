package com.team.lifestyle.ai;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.team.lifestyle.util.PhotoExif;

//휴대폰 원본 사진의 EXIF로 가로 화각 계산하는 테스트
public class PhotoExifTest {

	private static final Path PHOTO = Path.of("C:/lifestyle/test/phone.jpg");

	// 사진 크기와 EXIF로 계산한 가로 화각을 출력 (EXIF가 없으면 빈 값 출력)
	@Test
	void printHorizontalFov() throws Exception {
		assumeTrue(Files.exists(PHOTO), "휴대폰 원본 사진 없음");

		// 화각 계산에 사진 가로 세로 크기가 필요해서 이미지를 먼저 읽음
		BufferedImage image = ImageIO.read(PHOTO.toFile());
		System.out.printf("크기 %d x %d, 가로 화각 %s%n", image.getWidth(), image.getHeight(),
				new PhotoExif().horizontalFov(PHOTO, image.getWidth(), image.getHeight()));
	}
}
