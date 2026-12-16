package com.team.lifestyle.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.multipart.MultipartException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("본문 형식이 다르면 415")
    void mediaType() {
        assertEquals(415, handler.handleMediaType(new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN, java.util.List.of()))
                .getStatusCode().value());
    }

    @Test
    @DisplayName("동시 변경으로 실패하면 409 (그사이 지워짐, 잠금을 얻지 못함)")
    void concurrency() {
        assertEquals(409, handler.handleConcurrency(new ObjectOptimisticLockingFailureException("삭제됨", null)).getStatusCode().value());
        assertEquals(409, handler.handleConcurrency(new CannotAcquireLockException("deadlock")).getStatusCode().value());
    }

    @Test
    @DisplayName("DB 오류: 저장할 수 없는 글자(22021)만 400, 나머지(UNIQUE 위반 등)는 500")
    void dataAccess() {
        assertEquals(400, status("22021"));
        assertEquals(500, status("23505"));
    }

    @Test
    @DisplayName("깨진 업로드 요청은 400")
    void multipart() {
        assertEquals(400, handler.handleMultipart(new MultipartException("끊김")).getStatusCode().value());
    }

    private int status(String sqlState) {
        return handler.handleDataAccess(new DataIntegrityViolationException("오류", new SQLException("오류", sqlState)))
                .getStatusCode().value();
    }
}
