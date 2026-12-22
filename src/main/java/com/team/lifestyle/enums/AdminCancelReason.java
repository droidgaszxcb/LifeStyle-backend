package com.team.lifestyle.enums;

// 관리자가 주문을 취소할 때 고르는 사유 (F-ADM-12). 프론트 화면 상수 adminCancelReasons와 같은 값
public enum AdminCancelReason {
    OUT_OF_STOCK,     // 재고 부족
    PRODUCT_ERROR,    // 상품 정보 오류 (가격·옵션 표기 등)
    CUSTOMER_REQUEST, // 고객 요청 (고객센터 접수)
    OTHER             // 기타 → reasonDetail 필수
}
