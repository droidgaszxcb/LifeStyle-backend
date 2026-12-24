package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

class ImageStorageServiceTest {

    private static final byte[] JPG = HexFormat.of().parseHex("ffd8ffe000104a464946000101");
    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");
    private static final byte[] WEBP = "RIFF1234WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);

    @TempDir
    private Path uploadDir;

    private MockMultipartFile file(String contentType, byte[] content) {
        return new MockMultipartFile("image", "a", contentType, content);
    }

    @Test
    @DisplayName("진짜 jpg·png·webp는 통과한다")
    void allowsRealImages() {
        assertTrue(ImageStorageService.isAllowedImage(file("image/jpeg", JPG)));
        assertTrue(ImageStorageService.isAllowedImage(file("image/png", PNG)));
        assertTrue(ImageStorageService.isAllowedImage(file("image/webp", WEBP)));
    }

    @Test
    @DisplayName("사진이라고 적혀 있어도 내용이 사진이 아니면 거절한다")
    void rejectsFakeImages() {
        assertFalse(ImageStorageService.isAllowedImage(file("image/png", "x".getBytes(StandardCharsets.UTF_8))));
        assertFalse(ImageStorageService.isAllowedImage(file("image/jpeg", "<html></html>".getBytes(StandardCharsets.UTF_8))));
        assertFalse(ImageStorageService.isAllowedImage(file("image/png", "GIF89a1234567".getBytes(StandardCharsets.UTF_8))));
        assertFalse(ImageStorageService.isAllowedImage(file("image/webp", "RIFF1234WAVEfmt ".getBytes(StandardCharsets.UTF_8))));
        assertFalse(ImageStorageService.isAllowedImage(file("image/jpeg", new byte[0])));
    }

    @Test
    @DisplayName("내용이 사진이어도 Content-Type이 없거나 다른 종류면 거절한다")
    void rejectsOtherContentType() {
        assertFalse(ImageStorageService.isAllowedImage(file(null, PNG)));
        assertFalse(ImageStorageService.isAllowedImage(file("text/html", PNG)));
    }

    @Test
    @DisplayName("이름만 jpg로 바꾼 png는 실제 종류(png)로 저장하고, 내용은 그대로다")
    void savesWithRealExtension() throws Exception {
        ImageStorageService service = new ImageStorageService();
        ReflectionTestUtils.setField(service, "uploadDir", uploadDir.toString());

        String path = service.save(file("image/jpeg", PNG), "reviews/1");

        assertTrue(path.startsWith("reviews/1/") && path.endsWith(".png"));
        assertArrayEquals(PNG, Files.readAllBytes(uploadDir.resolve(path)));
        assertThrows(IllegalArgumentException.class,
                () -> service.save(file("image/jpeg", new byte[] { 1 }), "reviews/1"));
    }
}
