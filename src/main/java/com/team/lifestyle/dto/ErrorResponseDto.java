package com.team.lifestyle.dto;

import java.util.List;

import com.team.lifestyle.exception.ErrorCode;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ErrorResponseDto {

	private final String code;
	private final String message;
	private final List<FieldErrorDto> errors;

	// 필드 오류 한 건 (규칙 40: 필드마다 메시지 한 건)
	public record FieldErrorDto(String field, String message) {	
	}

	public static ErrorResponseDto of(ErrorCode errorCode) {
		return new ErrorResponseDto(errorCode.name(), errorCode.getMessage(), List.of());
	}

	public static ErrorResponseDto of(ErrorCode errorCode, List<FieldErrorDto> errors) {
		return new ErrorResponseDto(errorCode.name(), errorCode.getMessage(), errors);
	}

}
