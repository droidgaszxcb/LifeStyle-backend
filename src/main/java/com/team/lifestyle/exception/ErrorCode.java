package com.team.lifestyle.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

	// 공통
	INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
	FILE_TOO_LARGE(HttpStatus.BAD_REQUEST, "파일 크기가 너무 큽니다."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
	FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
	CONCURRENT_CHANGE(HttpStatus.CONFLICT, "그사이 다른 요청으로 내용이 바뀌었습니다. 새로고침 후 다시 시도해 주세요."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),
	AI_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 AI검색을 쓸 수 없습니다. 잠시 후 다시 시도하거나 키워드 검색을 이용해 주세요."),

	// 업무별 (필요할 때 추가)
	MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."),
	MEMBER_SUSPENDED(HttpStatus.UNAUTHORIZED, "이용이 정지된 계정입니다. 로그아웃되었습니다."),
	MEMBER_STATUS_NOT_CHANGEABLE(HttpStatus.CONFLICT, "회원 상태를 바꿀 수 없습니다."),
	PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다."),
	PRODUCT_IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 사진을 찾을 수 없습니다."),
	PRODUCT_IMAGE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "더 올릴 수 없습니다. 기존 사진을 먼저 삭제해 주세요."),
	MAIN_IMAGE_REQUIRED(HttpStatus.CONFLICT, "대표 사진은 1장 있어야 합니다. 새 대표 사진을 올린 뒤 삭제해 주세요."),
	OUT_OF_STOCK(HttpStatus.CONFLICT, "재고가 부족합니다."),
	AI_USAGE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "AI 사용 한도를 초과했습니다."),
	AI_REQUEST_IN_PROGRESS(HttpStatus.CONFLICT, "이미 처리 중인 요청이 있습니다. 완료 후 다시 시도해 주세요."),
	AI_RESULT_GONE(HttpStatus.GONE, "이미 전달된 결과입니다."),
	FITTING_RESULT_NOT_READY(HttpStatus.CONFLICT, "피팅 결과가 아직 준비되지 않았습니다."),
	PLACEMENT_RESULT_NOT_READY(HttpStatus.CONFLICT, "배치 결과가 아직 준비되지 않았습니다."),
	STOCK_CHANGED(HttpStatus.CONFLICT, "그사이 주문 등으로 재고가 바뀌었습니다. 새로고침 후 다시 입력해 주세요."),
	ORDER_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "주문 상품을 찾을 수 없습니다."),
	REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "리뷰를 찾을 수 없습니다."),
	REVIEW_NOT_ALLOWED(HttpStatus.CONFLICT, "배송 완료된 주문 상품만 리뷰를 작성할 수 있습니다."),
	REVIEW_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 리뷰를 작성한 주문 상품입니다."),
	OPTION_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 옵션을 찾을 수 없습니다."),
	CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "장바구니 항목을 찾을 수 없습니다."),
	CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리를 찾을 수 없습니다."),
	TAG_NOT_FOUND(HttpStatus.NOT_FOUND, "태그를 찾을 수 없습니다."),
	TAG_GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "태그 분류를 찾을 수 없습니다."),
	DUPLICATE_TAG(HttpStatus.CONFLICT, "같은 분류에 같은 이름의 태그가 있습니다."),
	DUPLICATE_TAG_GROUP(HttpStatus.CONFLICT, "같은 이름의 태그 분류가 있습니다."),
	DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다."),
	WITHDRAW_NOT_ALLOWED(HttpStatus.CONFLICT, "지금은 탈퇴할 수 없습니다."),
	NOT_PURCHASABLE(HttpStatus.CONFLICT, "구매할 수 없는 상품입니다."),
	ADDRESS_NOT_FOUND(HttpStatus.NOT_FOUND, "배송지를 찾을 수 없습니다."),
	ADDRESS_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "배송지는 최대 10개까지 저장할 수 있습니다."),
	ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."),
	ORDER_NOT_CANCELABLE(HttpStatus.CONFLICT, "주문 완료 상태에서만 취소할 수 있습니다."),
	ORDER_STATUS_NOT_CHANGEABLE(HttpStatus.CONFLICT, "지금 주문 상태에서는 처리할 수 없습니다."),
	PRICE_CHANGED(HttpStatus.CONFLICT, "상품 가격이 바뀌었습니다. 주문서를 다시 열어 금액을 확인해 주세요."),
	DUPLICATE_ORDER_REQUEST(HttpStatus.CONFLICT, "이미 다른 내용으로 처리된 주문 요청입니다. 주문서를 다시 열어 주세요."),
	// 회원가입: 이 소셜 계정은 이미 가입됨 (프론트 SignupPage가 이 코드로 "다시 로그인" 안내)
	ALREADY_SIGNED_UP(HttpStatus.CONFLICT, "이미 가입된 소셜 계정입니다. 다시 로그인해 주세요.");

	private final HttpStatus status;
	private final String message;

}
