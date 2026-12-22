package com.team.lifestyle.util;

import java.io.IOException;
import java.nio.file.Path;
import java.util.OptionalDouble;

import org.springframework.stereotype.Component;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Metadata;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;

@Component
public class PhotoExif {

	// 35mm 필름(36×24mm)의 대각선 길이 √(36² + 24²) 약 43.27mm
	// 35mm 환산 초점거리로 사진 화각을 계산할 때 사용	
	private static final double FULL_FRAME_DIAGONAL_MM = Math.hypot(36, 24);

	// 35mm 환산 초점거리로 가로 화각 계산
	// width, height = 이미지 픽셀 크기
	public OptionalDouble horizontalFov(Path file, int width, int height) {
		try {
			Metadata metadata = ImageMetadataReader.readMetadata(file.toFile());
			
			//
			ExifSubIFDDirectory exif = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
			
			if (exif == null || !exif.containsTag(ExifSubIFDDirectory.TAG_35MM_FILM_EQUIV_FOCAL_LENGTH)) {
				return OptionalDouble.empty();
			}
			
			// 사진 메타데이터의 35mm 환산 초점 거리 값 추출
			int focal35 = exif.getInt(ExifSubIFDDirectory.TAG_35MM_FILM_EQUIV_FOCAL_LENGTH);
			
			if (focal35 <= 0) {
				return OptionalDouble.empty();
			}
			
			double tanHalfDiagonal = FULL_FRAME_DIAGONAL_MM / (2.0 * focal35);
			double tanHalfHorizontal = tanHalfDiagonal * width / Math.hypot(width, height);
			
			//계산식을 통한 화각 계산 후 리턴
			return OptionalDouble.of(Math.toDegrees(2 * Math.atan(tanHalfHorizontal)));
			
		} catch (ImageProcessingException | IOException | MetadataException e) {
			return OptionalDouble.empty();
		}
	}
	
	// EXIF 회전 값: 1 그대로, 3 = 180°, 6 = 시계 방향 90°, 8 = 반시계 방향 90°. 없거나 읽지 못하면 1
	public int orientation(Path file) {
		try {
			Metadata metadata = ImageMetadataReader.readMetadata(file.toFile());
			ExifIFD0Directory ifd0 = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
			if (ifd0 == null || !ifd0.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
				return 1;
			}
			return ifd0.getInt(ExifIFD0Directory.TAG_ORIENTATION);
		} catch (ImageProcessingException | IOException | MetadataException e) {
			return 1;
		}
	}

}
