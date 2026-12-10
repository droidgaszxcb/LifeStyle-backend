package com.team.lifestyle.exception;

import java.util.List;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;

import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;
	private final List<FieldErrorDto> errors;

	public BusinessException(ErrorCode errorCode) {
		this(errorCode, List.of());
	}

	public BusinessException(ErrorCode errorCode, List<FieldErrorDto> errors) {
		super(errorCode.getMessage());
		this.errorCode = errorCode;
		this.errors = errors;
	}

	// 필드 오류 한 건을 바로 만들 때
	public BusinessException(ErrorCode errorCode, String field, String message) {
		this(errorCode, List.of(new FieldErrorDto(field, message)));
	}

}
