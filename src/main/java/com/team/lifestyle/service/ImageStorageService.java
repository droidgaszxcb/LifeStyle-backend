package com.team.lifestyle.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import lombok.extern.slf4j.Slf4j;

// 업로드 폴더(app.image.upload-dir)에 이미지 파일을 저장·삭제한다
// DB에는 이 클래스가 돌려준 상대 경로(예: reviews/15/3f9a….jpg)만 저장한다 (명세 공통 규칙 "이미지 주소")
@Slf4j
@Service
public class ImageStorageService {

    // 올릴 수 있는 이미지 종류
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final int HEADER_LENGTH = 12; // 종류를 알아내는 데 필요한 앞부분 길이 (WebP가 가장 길다)

    @Value("${app.image.upload-dir}")
    private String uploadDir;

    // Content-Type은 보내는 쪽이 마음대로 적을 수 있어서, 파일 내용도 진짜 jpg·png·webp인지 확인한다
    public static boolean isAllowedImage(MultipartFile file) {
        return file.getContentType() != null && ALLOWED_TYPES.contains(file.getContentType())
                && detectExtension(file) != null;
    }

    // 파일 앞부분의 고유한 값(파일 서명)으로 종류를 알아내 저장할 확장자를 돌려준다. 셋 다 아니면 null
    private static String detectExtension(MultipartFile file) {
        byte[] header;
        try (InputStream in = file.getInputStream()) {
            header = in.readNBytes(HEADER_LENGTH);
        } catch (IOException e) {
            throw new UncheckedIOException("이미지 확인 실패", e);
        }
        String hex = HexFormat.of().withUpperCase().formatHex(header);
        if (hex.startsWith("FFD8FF")) {
            return "jpg";
        }
        if (hex.startsWith("89504E470D0A1A0A")) {
            return "png";
        }
        // WebP: "RIFF" + 파일 크기 4바이트 + "WEBP"
        String text = new String(header, StandardCharsets.ISO_8859_1);
        return text.startsWith("RIFF") && text.startsWith("WEBP", 8) ? "webp" : null;
    }

    // 파일을 directory 아래에 겹치지 않는 이름으로 저장하고 상대 경로를 돌려준다
    // 나중에 DB 저장이 실패해서 트랜잭션이 롤백되면 저장한 파일도 지운다 (주인 없는 파일 방지)
    public String save(MultipartFile file, String directory) {
        String extension = detectExtension(file); // 이름만 바꾼 파일(png를 .jpg로)도 실제 종류에 맞게 저장
        if (extension == null) {
            throw new IllegalArgumentException("jpg, png, webp 이미지가 아닙니다."); // 부르는 쪽이 isAllowedImage로 먼저 거른다
        }
        String path = directory + "/" + UUID.randomUUID() + "." + extension;
        Path target = toFullPath(path);
        try {
            Files.createDirectories(target.getParent());
            file.transferTo(target);
        } catch (IOException e) {
            throw new UncheckedIOException("이미지 저장 실패: " + path, e);
        }

        runAfterTransaction(() -> delete(path), true);
        return path;
    }

    // DB 삭제가 커밋된 뒤에 파일을 지운다 (커밋 전에 지웠는데 롤백되면 DB에는 남고 파일만 사라지므로)
    public void deleteAfterCommit(List<String> paths) {
        if (paths.isEmpty()) {
            return;
        }
        runAfterTransaction(() -> paths.forEach(this::delete), false);
    }

    private void delete(String path) {
        try {
            Path file = toFullPath(path);
            Files.deleteIfExists(file);
            deleteFolderIfEmpty(file.getParent());
        } catch (IOException e) {
            // 파일 정리 실패는 사용자 요청을 실패시키지 않고 기록만 남긴다
            log.warn("이미지 삭제 실패: {}", path, e);
        }
    }

    // 리뷰 사진을 다 지우면 남는 빈 폴더(예: reviews/15)도 정리한다. 업로드 폴더 자체는 지우지 않는다
    private void deleteFolderIfEmpty(Path folder) throws IOException {
        if (folder == null || folder.equals(Paths.get(uploadDir).normalize())) {
            return;
        }
        try (Stream<Path> children = Files.list(folder)) {
            if (children.findAny().isEmpty()) {
                Files.deleteIfExists(folder);
            }
        } catch (NoSuchFileException | DirectoryNotEmptyException e) {
            // 이미 지워졌거나 그사이 다른 파일이 생긴 경우 그대로 둔다
        }
    }

    private Path toFullPath(String path) {
        return Paths.get(uploadDir).resolve(path).normalize();
    }

    // onRollback=true: 롤백됐을 때 실행, false: 커밋됐을 때 실행. 트랜잭션 밖이면 (커밋 쪽만) 바로 실행
    private void runAfterTransaction(Runnable action, boolean onRollback) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            if (!onRollback) {
                action.run();
            }
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                boolean rolledBack = status == STATUS_ROLLED_BACK;
                if (rolledBack == onRollback) {
                    action.run();
                }
            }
        });
    }
}
