package com.team.lifestyle.enums;

// 회원이 주문을 취소할 때 고르는 사유 (F-ORD-05). 프론트 화면 상수 memberCancelReasons와 같은 값
// 관리자 취소 사유(OUT_OF_STOCK 등)는 관리자 기능에서 따로 둔다
public enum MemberCancelReason {
    CHANGE_OF_MIND, // 단순 변심
    ORDER_MISTAKE,  // 주문 실수 (옵션·수량을 잘못 고름)
    REORDER,        // 다른 상품으로 다시 주문
    OTHER           // 기타 → reasonDetail 필수
}
