package com.team.lifestyle.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.PaymentMethod;
import com.team.lifestyle.enums.PaymentStatus;

// 주문 상세 = 주문 결과 화면(F-ORD-04) + 마이페이지 주문 상세(F-MYP-04) 같은 API
// 상품·배송지는 모두 "주문 당시" 복사본이라 나중에 상품·주소록이 바뀌어도 그대로다
public record OrderDetailDto(
        Long orderId,
        LocalDateTime createdAt,
        OrderStatus orderStatus,
        Long totalAmount,
        boolean cancelable,
        List<Item> items,
        Shipping shipping,
        Payment payment,
        Cancel cancel,
        List<History> histories) {

    // 주문 상품 한 줄 + 리뷰 버튼 정보
    //   reviewable = 배송 완료 + 아직 리뷰 없음 + 상품이 삭제되지 않음 → "리뷰 쓰기"
    //   reviewId가 있으면 → "리뷰 수정" (reviewRating으로 별점 표시)
    public record Item(
            Long orderItemId,
            Long productId,
            Long optionId,
            String productName,
            String optionName,
            Long unitPrice,
            int quantity,
            String imageUrl,
            boolean reviewable,
            Long reviewId,
            Integer reviewRating) {

        public static Item of(OrderItemDto item, boolean reviewable, Long reviewId, Integer reviewRating) {
            return new Item(item.orderItemId(), item.productId(), item.optionId(), item.productName(),
                    item.optionName(), item.unitPrice(), item.quantity(), item.imageUrl(),
                    reviewable, reviewId, reviewRating);
        }
    }

    // 배송지 (주문할 때 복사해 둔 값)
    public record Shipping(
            String recipientName,
            String recipientPhone,
            String postalCode,
            String address,
            String detailAddress,
            String deliveryRequest) {
    }

    // 모의 결제 (실제 금융정보 없음)
    public record Payment(
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            Long paymentAmount,
            LocalDateTime paidAt,
            LocalDateTime cancelledAt) {
    }

    // 취소된 주문만 (아니면 null). canceledBy = USER(본인 취소) / ADMIN(관리자 취소)
    public record Cancel(
            MemberRole canceledBy,
            String cancelReason,
            String reasonDetail,
            LocalDateTime cancelledAt) {
    }

    // 상태 변경 기록 (오래된 순). 누가 바꿨는지는 역할만 보여 준다 (관리자 회원 번호는 숨김)
    public record History(
            OrderStatus beforeStatus,
            OrderStatus afterStatus,
            MemberRole actorRole,
            LocalDateTime changedAt) {
    }
}
