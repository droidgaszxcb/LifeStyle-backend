package com.team.lifestyle.exception;

import java.sql.SQLException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.team.lifestyle.dto.ErrorResponseDto;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // PostgreSQL 오류 번호: character_not_in_repertoire
    private static final String INVALID_CHARACTER = "22021";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 우리가 직접 던진 업무 예외
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponseDto> handleBusiness(BusinessException e) {
        return toResponse(e.getErrorCode(), e.getErrors());
    }

    // JSON 본문 형식 오류
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponseDto> handleNotReadable(HttpMessageNotReadableException e) {
        return toResponse(ErrorCode.INVALID_INPUT, List.of());
    }

    // 필수 쿼리 파라미터 누락 (?page= 등)
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponseDto> handleMissingParam(MissingServletRequestParameterException e) {
        return toResponse(ErrorCode.INVALID_INPUT,
                List.of(new FieldErrorDto(e.getParameterName(), "필수 값입니다.")));
    }

    // 타입 오류 (/api/products/abc 처럼 숫자 자리에 문자)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponseDto> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return toResponse(ErrorCode.INVALID_INPUT,
                List.of(new FieldErrorDto(e.getName(), "형식이 올바르지 않습니다.")));
    }

    // 쿼리스트링을 객체로 받을 때(@ModelAttribute)와 @Valid 검증 실패 시 필드별 오류
    // (MethodArgumentNotValidException도 BindException을 상속하므로 여기서 함께 처리)
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ErrorResponseDto> handleBind(BindException e) {
        List<FieldErrorDto> errors = e.getFieldErrors().stream()
                .map(error -> new FieldErrorDto(error.getField(),
                        error.isBindingFailure() ? "형식이 올바르지 않습니다." : error.getDefaultMessage()))
                .toList();
        return toResponse(ErrorCode.INVALID_INPUT, errors);
    }

    // 업로드 파일 크기 초과
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponseDto> handleFileTooLarge(MaxUploadSizeExceededException e) {
        return toResponse(ErrorCode.FILE_TOO_LARGE, List.of());
    }

    // 업로드 요청이 깨짐 (전송이 중간에 끊김 등) → 400. 크기 초과는 위에서 따로 처리한다
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponseDto> handleMultipart(MultipartException e) {
        return toResponse(ErrorCode.INVALID_INPUT, List.of());
    }

    // 없는 주소
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponseDto> handleNotFound(NoResourceFoundException e) {
        return toResponse(ErrorCode.NOT_FOUND, List.of());
    }

    // 지원하지 않는 메서드 (GET 주소에 POST 등)
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseDto> handleMethod(HttpRequestMethodNotSupportedException e) {
        return toResponse(ErrorCode.METHOD_NOT_ALLOWED, List.of());
    }

    // 컨트롤러 안에서 난 권한 오류
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponseDto> handleAccessDenied(AccessDeniedException e) {
        return toResponse(ErrorCode.FORBIDDEN, List.of());
    }

    // 본문 형식이 다름 (JSON을 받는 주소에 폼을 보냄 등) → 415
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponseDto> handleMediaType(HttpMediaTypeNotSupportedException e) {
        return toResponse(ErrorCode.UNSUPPORTED_MEDIA_TYPE, List.of());
    }

    // 두 요청이 같은 데이터를 동시에 바꿔서 한쪽이 실패함 (그사이 지워짐, 서로 기다리다 멈춤) → 409. 데이터는 먼저 끝난 쪽 그대로
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<ErrorResponseDto> handleConcurrency(ConcurrencyFailureException e) {
        log.warn("동시 변경으로 실패한 요청: {}", e.getMessage());
        return toResponse(ErrorCode.CONCURRENT_CHANGE, List.of());
    }

    // DB 오류 중 "글자로 저장할 수 없는 값(NUL 문자)"만 입력 오류(400). 나머지는 예상 못 한 오류(500)
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponseDto> handleDataAccess(DataAccessException e) {
        if (e.getMostSpecificCause() instanceof SQLException sql && INVALID_CHARACTER.equals(sql.getSQLState())) {
            return toResponse(ErrorCode.INVALID_INPUT, List.of());
        }
        return handleUnexpected(e);
    }

    // 그 밖의 예상 못 한 오류 → 500, 스택 트레이스는 여기서 한 번만 기록
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDto> handleUnexpected(Exception e) {
        log.error("처리하지 못한 예외", e);
        return toResponse(ErrorCode.INTERNAL_SERVER_ERROR, List.of());
    }

    private ResponseEntity<ErrorResponseDto> toResponse(ErrorCode errorCode, List<FieldErrorDto> errors) {
        return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponseDto.of(errorCode, errors));
    }
}